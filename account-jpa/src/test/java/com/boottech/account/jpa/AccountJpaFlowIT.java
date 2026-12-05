/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.util.Map;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.boottech.account.core.AccountService;
import com.boottech.account.core.AccountUser;
import com.boottech.account.core.CreateAccount;
import com.boottech.account.core.IssuedLink;
import com.boottech.account.core.VerificationMail;
import com.boottech.account.core.VerifyResult;
import com.boottech.account.core.WelcomeMail;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;
import com.boottech.account.starter.AccountAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/** Starter + account-jpa on PostgreSQL: a product that only provides its mail, provisioning and directory. */
@Testcontainers
class AccountJpaFlowIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static class Directory implements UserDirectoryPort {
        @Override
        public AccountUser getUser(String userId) {
            return new AccountUser(userId, "ana@example.com", "Ana", "fr", false);
        }

        @Override
        public void setPassword(String userId, String newPassword) {}

        @Override
        public void enableAndVerifyEmail(String userId) {}

        @Override
        public void delete(String userId) {}
    }

    static class Mail implements VerificationMailPort {
        @Override
        public void sendVerification(VerificationMail mail) {}

        @Override
        public void sendWelcome(WelcomeMail mail) {}
    }

    @Test
    void createsVerifiesAndStoresNoClearEmail() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        DataSourceAutoConfiguration.class,
                        LiquibaseAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class,
                        TransactionAutoConfiguration.class,
                        AccountJpaAutoConfiguration.class,
                        AccountAutoConfiguration.class))
                .withBean(Directory.class)
                .withBean(Mail.class)
                .withBean(TenantProvisioningPort.class, () -> record -> {})
                .withPropertyValues(
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "spring.liquibase.change-log=classpath:db/changelog/boottech-account/account-changelog.xml",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "boottech.account.signing-key=" + "k".repeat(64),
                        "boottech.account.processes.OWNER.token-lifetime=1h")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AccountService service = context.getBean(AccountService.class);

                    IssuedLink link = service.createPending(
                            new CreateAccount("u-flow", "Ana@Example.com", "OWNER", "org-1", Map.of("k", "v")));
                    assertThat(service.verify(link.token(), "OWNER")).isEqualTo(VerifyResult.VERIFIED);
                    assertThat(service.verify(link.token(), "OWNER")).isEqualTo(VerifyResult.ALREADY_VERIFIED);

                    JdbcTemplate jdbc = new JdbcTemplate(context.getBean(DataSource.class));
                    assertThat(jdbc.queryForObject(
                                    "select status from account_verification where user_id = 'u-flow'", String.class))
                            .isEqualTo("ACTIVE");
                    String row = jdbc.queryForObject(
                            "select row_to_json(a)::text from account_verification a where user_id = 'u-flow'",
                            String.class);
                    assertThat(row).doesNotContainIgnoringCase("ana@example.com");
                });
    }
}
