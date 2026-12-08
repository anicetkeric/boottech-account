/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.port.AccountTokenRepositoryPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** The adapter on a real PostgreSQL, the table created from the shipped reference DDL and validated by Hibernate. */
class JpaAccountTokenRepositoryIT {

    static ApplicationContextRunner database() {
        return JpaTestDatabase.jpa(AccountEntity.DEFAULT_TABLE);
    }

    private static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");

    private static AccountRecord pending(String process, Instant createdAt) {
        String unique = UUID.randomUUID().toString();
        return new AccountRecord(
                UUID.randomUUID(),
                "user-" + unique,
                ("e" + unique.replace("-", "")).substring(0, 33),
                process,
                "org-1",
                AccountStatus.PENDING_VERIFICATION,
                "n".repeat(64),
                createdAt,
                0,
                createdAt,
                createdAt,
                0L,
                Map.of("slot", "42"));
    }

    @Test
    void schemaMatchesTheEntityAndTheAdapterIsRegistered() {
        database().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AccountTokenRepositoryPort.class))
                    .isInstanceOf(JpaAccountTokenRepositoryAdapter.class);
        });
    }

    @Test
    void savesAndReadsBackEveryField() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord record = pending("OWNER", Instant.now().truncatedTo(ChronoUnit.MICROS));

            AccountRecord saved = repository.insert(record);

            assertThat(saved).isEqualTo(record);
            assertThat(repository.findByUserId(record.userId())).contains(saved);
            assertThat(repository.findByEmailHash(record.emailHash())).contains(saved);
            assertThat(repository.findByUserId("nobody")).isEmpty();
            String context2 = JpaTestDatabase.jdbc()
                    .queryForObject(
                            "select context::text from account_verification where id = ?", String.class, record.id());
            assertThat(context2).contains("\"slot\"").contains("\"42\"");
        });
    }

    @Test
    void anUpdateIncrementsTheVersionAndAStaleOneIsRefused() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.insert(pending("OWNER", T0));

            AccountRecord active = repository.update(saved.withActive(T0.plusSeconds(5)));

            assertThat(active.version()).isEqualTo(1L);
            assertThat(active.status()).isEqualTo(AccountStatus.ACTIVE);
            assertThatThrownBy(() -> repository.update(saved.withNewLink("m".repeat(64), T0.plusSeconds(6))))
                    .isInstanceOf(OptimisticLockingFailureException.class)
                    .hasMessageNotContaining(saved.userId());
            assertThat(repository.findByUserId(saved.userId()).orElseThrow().status())
                    .isEqualTo(AccountStatus.ACTIVE);
        });
    }

    @Test
    void anUpdateOfADeletedRowIsRefusedAndDoesNotReinsertIt() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.insert(pending("OWNER", T0));
            repository.deleteByUserId(saved.userId());

            assertThatThrownBy(() -> repository.update(saved.withActive(T0.plusSeconds(5))))
                    .isInstanceOf(OptimisticLockingFailureException.class);
            assertThat(repository.findByUserId(saved.userId())).isEmpty();
            assertThat(repository.findByEmailHash(saved.emailHash())).isEmpty();
        });
    }

    @Test
    void deletePendingGoesOnlyForAPendingRecordAtThatVersion() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.insert(pending("OWNER", T0));
            AccountRecord active = repository.update(saved.withActive(T0.plusSeconds(5)));

            assertThat(repository.deletePending(saved.userId(), saved.version()))
                    .isFalse();
            assertThat(repository.deletePending(saved.userId(), active.version()))
                    .isFalse();
            assertThat(repository.findByUserId(saved.userId())).isPresent();

            AccountRecord pending = repository.insert(pending("OWNER", T0));
            assertThat(repository.deletePending(pending.userId(), pending.version() + 1))
                    .isFalse();
            assertThat(repository.deletePending(pending.userId(), pending.version()))
                    .isTrue();
            assertThat(repository.findByUserId(pending.userId())).isEmpty();
        });
    }

    @Test
    void theEmailHashAndTheUserAreUnique() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord first = repository.insert(pending("OWNER", T0));
            AccountRecord sameEmail = pending("OWNER", T0);
            AccountRecord clash = new AccountRecord(
                    sameEmail.id(),
                    sameEmail.userId(),
                    first.emailHash(),
                    "OWNER",
                    null,
                    AccountStatus.PENDING_VERIFICATION,
                    sameEmail.nonceHash(),
                    T0,
                    0,
                    T0,
                    T0,
                    0L,
                    null);

            assertThatThrownBy(() -> repository.insert(clash)).isInstanceOf(DataIntegrityViolationException.class);
        });
    }

    @Test
    void findsOnlyOldPendingRecordsOfTheProcessOldestFirst() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            String process = "CLEANUP-" + UUID.randomUUID();
            AccountRecord oldest = repository.insert(pending(process, T0.minusSeconds(300)));
            AccountRecord old = repository.insert(pending(process, T0.minusSeconds(200)));
            AccountRecord older = repository.insert(pending(process, T0.minusSeconds(250)));
            repository.insert(pending(process, T0.plusSeconds(10)));
            repository.update(
                    repository.insert(pending(process, T0.minusSeconds(400))).withActive(T0));
            repository.insert(pending("OTHER-" + UUID.randomUUID(), T0.minusSeconds(500)));

            List<AccountRecord> found = repository.findPendingCreatedBefore(process, T0, 10);

            assertThat(found).extracting(AccountRecord::id).containsExactly(oldest.id(), older.id(), old.id());
            assertThat(repository.findPendingCreatedBefore(process, T0, 2)).hasSize(2);
        });
    }

    @Test
    void keysetPagingWalksPastTheRecordsAlreadyExamined() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            String process = "PAGING-" + UUID.randomUUID();
            for (int i = 0; i < 5; i++) {
                repository.insert(pending(process, T0.minusSeconds(100 - i / 2)));
            }

            List<AccountRecord> first = repository.findPendingCreatedBefore(process, T0, null, 2);
            List<AccountRecord> second = repository.findPendingCreatedBefore(process, T0, first.getLast(), 2);
            List<AccountRecord> third = repository.findPendingCreatedBefore(process, T0, second.getLast(), 2);

            assertThat(first).hasSize(2);
            assertThat(second).hasSize(2);
            assertThat(third).hasSize(1);
            assertThat(Stream.of(first, second, third).flatMap(List::stream))
                    .extracting(AccountRecord::id)
                    .doesNotHaveDuplicates()
                    .hasSize(5);
        });
    }

    @Test
    void deletesByUserIdAndToleratesAnAbsentOne() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.insert(pending("OWNER", T0));

            repository.deleteByUserId(saved.userId());
            repository.deleteByUserId("nobody");

            assertThat(repository.findByUserId(saved.userId())).isEmpty();
        });
    }

    @Test
    void theTableNameIsConfigurable() {
        JpaTestDatabase.jpa("email_verification").run(context -> {
            assertThat(context).hasNotFailed();
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.insert(pending("OWNER", T0));

            assertThat(repository.findByUserId(saved.userId())).contains(saved);
            assertThat(JpaTestDatabase.jdbc()
                            .queryForObject(
                                    "select count(*) from email_verification where user_id = ?",
                                    Integer.class,
                                    saved.userId()))
                    .isEqualTo(1);
            assertThat(JpaTestDatabase.jdbc()
                            .queryForObject(
                                    "select count(*) from account_verification where user_id = ?",
                                    Integer.class,
                                    saved.userId()))
                    .isZero();
        });
    }

    @Test
    void timestampsAreStoredInUtc() {
        database().run(context -> {
            AccountRecord saved =
                    context.getBean(AccountTokenRepositoryPort.class).insert(pending("OWNER", T0));
            assertThat(JpaTestDatabase.jdbc()
                            .queryForObject(
                                    "select to_char(created_on, 'YYYY-MM-DD HH24:MI') from account_verification"
                                            + " where id = ?",
                                    String.class,
                                    saved.id()))
                    .isEqualTo("2026-12-05 10:00");
        });
    }

    @Test
    void aProductRepositoryWins() {
        AccountTokenRepositoryPort own = mock(AccountTokenRepositoryPort.class);
        database()
                .withBean(AccountTokenRepositoryPort.class, () -> own)
                .run(context -> assertThat(context.getBean(AccountTokenRepositoryPort.class))
                        .isSameAs(own));
    }
}
