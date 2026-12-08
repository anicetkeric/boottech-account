/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.AcceptResult;
import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.model.CreateAccount;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.model.VerificationMail;
import com.boottech.account.core.model.VerifyResult;
import com.boottech.account.core.model.WelcomeMail;
import com.boottech.account.core.port.AccountTokenRepositoryPort;
import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;
import com.boottech.account.core.service.AccountService;
import com.boottech.account.starter.BootTechAccountAutoConfiguration;
import com.boottech.account.starter.redis.RedisAttemptCounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Starter + account-jpa on PostgreSQL and Redis, the product providing only its mail, provisioning and an in-memory
 * directory: the whole lifecycle of account-verification Part L2.
 */
@Testcontainers
class AccountJpaFlowIT {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");

    static class TestClock extends Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(T0);

        @Override
        public ZoneId getZone() {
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

        void advance(Duration duration) {
            now.set(now.get().plus(duration));
        }
    }

    static class Directory implements UserDirectoryPort {
        final List<String> enabled = new ArrayList<>();
        final List<String> deleted = new ArrayList<>();

        @Override
        public AccountUser getUser(String userId) {
            return new AccountUser(userId, userId + "@example.com", "Ana", "fr", enabled.contains(userId));
        }

        @Override
        public void setPassword(String userId, String newPassword) {}

        @Override
        public void enableAndVerifyEmail(String userId) {
            enabled.add(userId);
        }

        @Override
        public void delete(String userId) {
            deleted.add(userId);
        }
    }

    static class Mail implements VerificationMailPort {
        final List<VerificationMail> sent = new ArrayList<>();

        @Override
        public void sendVerification(VerificationMail mail) {
            sent.add(mail);
        }

        @Override
        public void sendWelcome(WelcomeMail mail) {}
    }

    private ApplicationContextRunner product() {
        return JpaTestDatabase.jpa(AccountEntity.DEFAULT_TABLE)
                .withConfiguration(
                        AutoConfigurations.of(DataRedisAutoConfiguration.class, BootTechAccountAutoConfiguration.class))
                .withBean(TestClock.class, TestClock::new)
                .withBean(Directory.class)
                .withBean(Mail.class)
                .withBean(TenantProvisioningPort.class, () -> record -> {})
                .withPropertyValues(
                        "spring.data.redis.host=" + REDIS.getHost(),
                        "spring.data.redis.port=" + REDIS.getMappedPort(6379),
                        "boottech.account.counters.key-prefix=flow-" + UUID.randomUUID() + ":",
                        "boottech.account.signing-key=" + "k".repeat(64),
                        "boottech.account.processes.OWNER.token-lifetime=1h",
                        "boottech.account.processes.OWNER.unverified-ttl=7d",
                        "boottech.account.processes.INVITE.token-lifetime=72h");
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    @Test
    void verifiesThenAnswersAlreadyVerifiedAndStoresNoClearEmail() {
        product().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AttemptCounterPort.class)).isInstanceOf(RedisAttemptCounter.class);
            AccountService service = context.getBean(AccountService.class);
            String user = unique("owner");

            IssuedLink link = service.createPending(
                    new CreateAccount(user, "Ana." + user + "@Example.com", "OWNER", "org-1", Map.of("k", "v")));
            service.deliver(link);
            assertThat(service.verify(link.token(), "OWNER")).isEqualTo(VerifyResult.VERIFIED);
            assertThat(service.verify(link.token(), "OWNER")).isEqualTo(VerifyResult.ALREADY_VERIFIED);

            String row = JpaTestDatabase.jdbc()
                    .queryForObject(
                            "select row_to_json(a)::text from account_verification a where user_id = ?",
                            String.class,
                            user);
            assertThat(row).contains("ACTIVE").doesNotContainIgnoringCase("@example.com");
        });
    }

    @Test
    void acceptsAnInvitationOnce() {
        product().run(context -> {
            AccountService service = context.getBean(AccountService.class);
            String user = unique("invited");
            IssuedLink link =
                    service.createPending(new CreateAccount(user, user + "@example.com", "INVITE", "org-1", null));

            assertThat(service.acceptInvitation(link.token(), "Sup3r-secret-pw", "INVITE"))
                    .isEqualTo(AcceptResult.ACCEPTED);
            assertThat(service.acceptInvitation(link.token(), "Sup3r-secret-pw", "INVITE"))
                    .isEqualTo(AcceptResult.ALREADY_DONE);
            assertThat(context.getBean(Directory.class).enabled).containsExactly(user);
        });
    }

    @Test
    void sixResendsGiveTheSameOutcomeForAKnownAndAnUnknownEmail() {
        product().run(context -> {
            AccountService service = context.getBean(AccountService.class);
            Mail mail = context.getBean(Mail.class);
            String user = unique("known");
            String known = user + "@example.com";
            String unknown = unique("nobody") + "@example.com";
            service.createPending(new CreateAccount(user, known, "OWNER", null, null));

            for (int i = 0; i < 5; i++) {
                service.resendPublic(known);
                service.resendPublic(unknown);
            }
            AccountException knownSixth =
                    catchThrowableOfType(AccountException.class, () -> service.resendPublic(known));
            AccountException unknownSixth =
                    catchThrowableOfType(AccountException.class, () -> service.resendPublic(unknown));

            assertThat(knownSixth.getCode()).isEqualTo(AccountErrorCode.TOO_MANY_ATTEMPTS);
            assertThat(unknownSixth.getCode()).isEqualTo(knownSixth.getCode());
            assertThat(unknownSixth.getLockedUntil()).isEqualTo(knownSixth.getLockedUntil());
            assertThat(mail.sent)
                    .hasSize(5)
                    .allSatisfy(m -> assertThat(m.email()).isEqualTo(known));
        });
    }

    @Test
    void cleanupDeletesOnlyOldPendingRecordsOfTheProcess() {
        product().run(context -> {
            AccountService service = context.getBean(AccountService.class);
            TestClock clock = context.getBean(TestClock.class);
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            // isolate from rows of the other tests: start far in the future
            clock.advance(Duration.ofDays(3650 + (long) (Math.random() * 1000)));

            String oldPending = unique("old");
            String oldActive = unique("active");
            String oldInvite = unique("invite");
            service.createPending(new CreateAccount(oldPending, oldPending + "@example.com", "OWNER", null, null));
            IssuedLink active = service.createPending(
                    new CreateAccount(oldActive, oldActive + "@example.com", "OWNER", null, null));
            service.verify(active.token(), "OWNER");
            service.createPending(new CreateAccount(oldInvite, oldInvite + "@example.com", "INVITE", null, null));
            clock.advance(Duration.ofDays(8));
            String recent = unique("recent");
            service.createPending(new CreateAccount(recent, recent + "@example.com", "OWNER", null, null));

            List<String> deleted = new ArrayList<>();
            int count = service.cleanupPending("OWNER", record -> deleted.add(record.userId()), 100);

            assertThat(deleted).contains(oldPending).doesNotContain(oldActive, oldInvite, recent);
            assertThat(count).isEqualTo(deleted.size());
            assertThat(repository.findByUserId(oldPending)).isEmpty();
            assertThat(repository.findByUserId(oldActive).map(AccountRecord::status))
                    .contains(AccountStatus.ACTIVE);
            assertThat(repository.findByUserId(oldInvite)).isPresent();
            assertThat(repository.findByUserId(recent)).isPresent();
        });
    }
}
