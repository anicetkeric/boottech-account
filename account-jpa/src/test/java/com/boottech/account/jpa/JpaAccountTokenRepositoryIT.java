/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.boottech.account.core.AccountRecord;
import com.boottech.account.core.AccountStatus;
import com.boottech.account.core.port.AccountTokenRepositoryPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * The adapter on a real PostgreSQL, the table created by the library's Liquibase changelog and validated by Hibernate.
 */
@Testcontainers
class JpaAccountTokenRepositoryIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static ApplicationContextRunner database() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        DataSourceAutoConfiguration.class,
                        LiquibaseAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class,
                        TransactionAutoConfiguration.class,
                        AccountJpaAutoConfiguration.class))
                .withPropertyValues(
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "spring.liquibase.change-log=classpath:db/changelog/boottech-account/account-changelog.xml",
                        "spring.jpa.hibernate.ddl-auto=validate");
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
            assertThat(context.getBean(AccountTokenRepositoryPort.class)).isInstanceOf(JpaAccountTokenRepository.class);
        });
    }

    @Test
    void savesAndReadsBackEveryField() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord record = pending("OWNER", Instant.now().truncatedTo(ChronoUnit.MICROS));

            AccountRecord saved = repository.save(record);

            assertThat(saved).isEqualTo(record);
            assertThat(repository.findByUserId(record.userId())).contains(saved);
            assertThat(repository.findByEmailHash(record.emailHash())).contains(saved);
            assertThat(repository.findByUserId("nobody")).isEmpty();
            String context2 = new JdbcTemplate(context.getBean(DataSource.class))
                    .queryForObject(
                            "select context::text from account_verification where id = ?", String.class, record.id());
            assertThat(context2).contains("\"slot\"").contains("\"42\"");
        });
    }

    @Test
    void anUpdateIncrementsTheVersionAndAStaleOneIsRefused() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.save(pending("OWNER", T0));

            AccountRecord active = repository.save(saved.withActive(T0.plusSeconds(5)));

            assertThat(active.version()).isEqualTo(1L);
            assertThat(active.status()).isEqualTo(AccountStatus.ACTIVE);
            assertThatThrownBy(() -> repository.save(saved.withNewLink("m".repeat(64), T0.plusSeconds(6))))
                    .isInstanceOf(OptimisticLockingFailureException.class)
                    .hasMessageNotContaining(saved.userId());
            assertThat(repository.findByUserId(saved.userId()).orElseThrow().status())
                    .isEqualTo(AccountStatus.ACTIVE);
        });
    }

    @Test
    void theEmailHashAndTheUserAreUnique() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord first = repository.save(pending("OWNER", T0));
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

            assertThatThrownBy(() -> repository.save(clash)).isInstanceOf(DataIntegrityViolationException.class);
        });
    }

    @Test
    void findsOnlyOldPendingRecordsOfTheProcessOldestFirst() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            String process = "CLEANUP-" + UUID.randomUUID();
            AccountRecord oldest = repository.save(pending(process, T0.minusSeconds(300)));
            AccountRecord old = repository.save(pending(process, T0.minusSeconds(200)));
            AccountRecord older = repository.save(pending(process, T0.minusSeconds(250)));
            repository.save(pending(process, T0.plusSeconds(10)));
            repository.save(
                    repository.save(pending(process, T0.minusSeconds(400))).withActive(T0));
            repository.save(pending("OTHER-" + UUID.randomUUID(), T0.minusSeconds(500)));

            List<AccountRecord> found = repository.findPendingCreatedBefore(process, T0, 10);

            assertThat(found).extracting(AccountRecord::id).containsExactly(oldest.id(), older.id(), old.id());
            assertThat(repository.findPendingCreatedBefore(process, T0, 2)).hasSize(2);
        });
    }

    @Test
    void deletesByUserIdAndToleratesAnAbsentOne() {
        database().run(context -> {
            AccountTokenRepositoryPort repository = context.getBean(AccountTokenRepositoryPort.class);
            AccountRecord saved = repository.save(pending("OWNER", T0));

            repository.deleteByUserId(saved.userId());
            repository.deleteByUserId("nobody");

            assertThat(repository.findByUserId(saved.userId())).isEmpty();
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
