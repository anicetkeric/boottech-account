/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.redis;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.settings.AttemptPolicy;
import com.boottech.account.core.settings.ResendPolicy;

/**
 * {@link AttemptCounterPort} on Redis: each step is one Lua script, so concurrent requests on several nodes see one
 * counter. Keys are the hashed keys of the core behind a prefix; a hash expires 24 h after its last write. Times come
 * from the injected {@link Clock} (epoch milliseconds), not from the Redis server.
 */
public class RedisAttemptCounter implements AttemptCounterPort {

    static final Duration ENTRY_TTL = Duration.ofHours(24);

    private static final String F_LOCKED_UNTIL = "lockedUntil";

    /**
     * KEYS[1] counter; ARGV: now, window, max, ttl seconds, then the lock durations (ms). Returns {outcome,
     * lockedUntil} with outcome 0 = ALLOWED, 1 = LOCKED, 2 = TOO_MANY.
     */
    private static final String RESEND_LUA = """
            local k = KEYS[1]
            local now = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local max = tonumber(ARGV[3])
            local ttl = tonumber(ARGV[4])
            local steps = #ARGV - 4
            local lockEnd = tonumber(redis.call('HGET', k, 'lockedUntil') or '0')
            if lockEnd > now then
              return {1, lockEnd}
            end
            local windowStart = tonumber(redis.call('HGET', k, 'windowStart') or '-1')
            local count = tonumber(redis.call('HGET', k, 'count') or '0')
            if windowStart < 0 or now >= windowStart + window then
              windowStart = now
              count = 0
              redis.call('HSET', k, 'windowStart', windowStart, 'count', 0)
            end
            if count >= max then
              local locks = tonumber(redis.call('HGET', k, 'locks') or '0')
              local step = math.min(locks, steps - 1)
              lockEnd = now + tonumber(ARGV[5 + step])
              redis.call('HSET', k, 'lockedUntil', lockEnd, 'locks', locks + 1)
              redis.call('EXPIRE', k, ttl)
              return {2, lockEnd}
            end
            redis.call('HSET', k, 'count', count + 1)
            redis.call('EXPIRE', k, ttl)
            return {0, 0}
            """;

    /** KEYS[1] counter; ARGV: now, max, lock duration (ms), ttl seconds. Returns the new count. */
    private static final String FAILED_LUA = """
            local k = KEYS[1]
            local now = tonumber(ARGV[1])
            local max = tonumber(ARGV[2])
            local lockMs = tonumber(ARGV[3])
            local ttl = tonumber(ARGV[4])
            local lockEnd = tonumber(redis.call('HGET', k, 'lockedUntil') or '0')
            local count = tonumber(redis.call('HGET', k, 'count') or '0')
            if lockEnd > 0 and now >= lockEnd then
              count = 0
              redis.call('HDEL', k, 'lockedUntil')
            end
            count = count + 1
            redis.call('HSET', k, 'count', count)
            if count >= max then
              redis.call('HSET', k, 'lockedUntil', now + lockMs)
            end
            redis.call('EXPIRE', k, ttl)
            return count
            """;

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RESEND_SCRIPT = new DefaultRedisScript<>(RESEND_LUA, List.class);

    private static final RedisScript<Long> FAILED_SCRIPT = new DefaultRedisScript<>(FAILED_LUA, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;
    private final String keyPrefix;

    public RedisAttemptCounter(StringRedisTemplate redis, Clock clock, String keyPrefix) {
        this.redis = redis;
        this.clock = clock;
        this.keyPrefix = keyPrefix;
    }

    @Override
    public Result registerResend(String key, ResendPolicy policy) {
        List<String> args = new ArrayList<>();
        args.add(Long.toString(clock.millis()));
        args.add(Long.toString(policy.window().toMillis()));
        args.add(Integer.toString(policy.maxPerWindow()));
        args.add(Long.toString(ENTRY_TTL.toSeconds()));
        policy.lockDurations().forEach(d -> args.add(Long.toString(d.toMillis())));

        List<?> reply = redis.execute(RESEND_SCRIPT, List.of(keyPrefix + key), args.toArray());
        if (reply == null || reply.size() != 2) {
            throw new IllegalStateException("Unexpected reply of the resend counter script");
        }
        long outcome = ((Number) reply.get(0)).longValue();
        Instant lockedUntil = Instant.ofEpochMilli(((Number) reply.get(1)).longValue());
        return switch ((int) outcome) {
            case 0 -> Result.allowed();
            case 1 -> new Result(Outcome.LOCKED, lockedUntil);
            case 2 -> new Result(Outcome.TOO_MANY, lockedUntil);
            default -> throw new IllegalStateException("Unexpected outcome of the resend counter script");
        };
    }

    @Override
    public Optional<Instant> failedAttemptLock(String key) {
        Object value = redis.opsForHash().get(keyPrefix + key, F_LOCKED_UNTIL);
        if (value == null) {
            return Optional.empty();
        }
        Instant lockedUntil = Instant.ofEpochMilli(Long.parseLong(value.toString()));
        return clock.instant().isBefore(lockedUntil) ? Optional.of(lockedUntil) : Optional.empty();
    }

    @Override
    public void registerFailedAttempt(String key, AttemptPolicy policy) {
        redis.execute(
                FAILED_SCRIPT,
                List.of(keyPrefix + key),
                Long.toString(clock.millis()),
                Integer.toString(policy.maxFailed()),
                Long.toString(policy.lockDuration().toMillis()),
                Long.toString(ENTRY_TTL.toSeconds()));
    }

    @Override
    public void resetFailedAttempts(String key) {
        redis.delete(keyPrefix + key);
    }
}
