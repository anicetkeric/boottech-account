/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.boottech.account.core.port.AttemptCounterPort.Outcome;
import com.boottech.account.core.port.AttemptCounterPort.Result;
import com.boottech.account.core.settings.AttemptPolicy;
import com.boottech.account.core.settings.ResendPolicy;
import com.boottech.account.starter.redis.RedisAttemptCounter;

import static org.assertj.core.api.Assertions.assertThat;

/** The Redis counter behaves like the in-memory one of the core (5 per hour, locks 1 / 5 / 15 min, 24 h expiry). */
@Testcontainers
class RedisAttemptCounterIT {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-05T10:00:00Z"));
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    private RedisAttemptCounter counter;
    private String key;

    @BeforeAll
    static void connect() {
        factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        factory.afterPropertiesSet();
        factory.start();
        redis = new StringRedisTemplate(factory);
        redis.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        factory.destroy();
    }

    @BeforeEach
    void newKey() {
        counter = new RedisAttemptCounter(redis, clock, "test:account:");
        key = "resend:" + UUID.randomUUID();
    }

    private void advance(Duration duration) {
        now.set(now.get().plus(duration));
    }

    @Test
    void allowsFiveThenLocksWithEscalatingDurations() {
        ResendPolicy policy = ResendPolicy.defaults();
        for (int i = 0; i < 5; i++) {
            assertThat(counter.registerResend(key, policy).outcome()).isEqualTo(Outcome.ALLOWED);
        }
        Instant start = now.get();
        assertThat(counter.registerResend(key, policy)).isEqualTo(new Result(Outcome.TOO_MANY, start.plusSeconds(60)));
        assertThat(counter.registerResend(key, policy)).isEqualTo(new Result(Outcome.LOCKED, start.plusSeconds(60)));

        advance(Duration.ofMinutes(1));
        Result second = counter.registerResend(key, policy);
        assertThat(second).isEqualTo(new Result(Outcome.TOO_MANY, now.get().plus(Duration.ofMinutes(5))));

        advance(Duration.ofMinutes(5));
        assertThat(counter.registerResend(key, policy).lockedUntil())
                .isEqualTo(now.get().plus(Duration.ofMinutes(15)));
        advance(Duration.ofMinutes(15));
        assertThat(counter.registerResend(key, policy).lockedUntil())
                .as("the last duration repeats")
                .isEqualTo(now.get().plus(Duration.ofMinutes(15)));
    }

    @Test
    void aNewWindowRestartsTheCount() {
        ResendPolicy policy = new ResendPolicy(2, Duration.ofHours(1), List.of(Duration.ofMinutes(1)));
        counter.registerResend(key, policy);
        counter.registerResend(key, policy);
        advance(Duration.ofHours(1));
        assertThat(counter.registerResend(key, policy).outcome()).isEqualTo(Outcome.ALLOWED);
    }

    @Test
    void entriesExpireWithinADay() {
        counter.registerResend(key, ResendPolicy.defaults());
        Long ttl = redis.getExpire("test:account:" + key);
        assertThat(ttl).isPositive().isLessThanOrEqualTo(Duration.ofHours(24).toSeconds());
    }

    @Test
    void theResendCounterIsAtomicUnderConcurrentRequests() throws Exception {
        ResendPolicy policy = ResendPolicy.defaults();
        try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
            List<Future<Result>> results = new ArrayList<>();
            CountDownLatch start = new CountDownLatch(1);
            for (int i = 0; i < 20; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return counter.registerResend(key, policy);
                }));
            }
            start.countDown();
            long allowed = 0;
            for (Future<Result> result : results) {
                if (result.get().outcome() == Outcome.ALLOWED) {
                    allowed++;
                }
            }
            assertThat(allowed).isEqualTo(policy.maxPerWindow());
        }
    }

    @Test
    void failedAttemptsLockAndReset() {
        AttemptPolicy policy = new AttemptPolicy(3, Duration.ofMinutes(15));
        String accept = "attempt:" + UUID.randomUUID();
        counter.registerFailedAttempt(accept, policy);
        counter.registerFailedAttempt(accept, policy);
        assertThat(counter.failedAttemptLock(accept)).isEmpty();
        counter.registerFailedAttempt(accept, policy);
        assertThat(counter.failedAttemptLock(accept)).contains(now.get().plus(Duration.ofMinutes(15)));

        advance(Duration.ofMinutes(15));
        assertThat(counter.failedAttemptLock(accept)).isEmpty();
        counter.registerFailedAttempt(accept, policy);
        assertThat(counter.failedAttemptLock(accept))
                .as("an expired lock restarts the count")
                .isEmpty();

        counter.registerFailedAttempt(accept, policy);
        counter.registerFailedAttempt(accept, policy);
        assertThat(counter.failedAttemptLock(accept)).isPresent();
        counter.resetFailedAttempts(accept);
        assertThat(counter.failedAttemptLock(accept)).isEmpty();
    }
}
