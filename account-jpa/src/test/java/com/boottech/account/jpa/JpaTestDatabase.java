/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One PostgreSQL for the ITs. Tables are created from the reference DDL shipped in the jar, the way a product copies
 * it, then Hibernate validates the entity against them.
 */
final class JpaTestDatabase {

    static final String REFERENCE_DDL = "/ddl/account-verification-reference.sql";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    private static final Set<String> CREATED = new HashSet<>();

    private JpaTestDatabase() {}

    static synchronized void createTable(String tableName) {
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
        }
        if (CREATED.add(tableName)) {
            String ddl = referenceDdl().replace(AccountEntity.DEFAULT_TABLE, tableName);
            JdbcTemplate jdbc = jdbc();
            for (String statement : ddl.replaceAll("(?m)^--.*$", "").split(";")) {
                if (!statement.isBlank()) {
                    jdbc.execute(statement);
                }
            }
        }
    }

    static String referenceDdl() {
        try (InputStream in = JpaTestDatabase.class.getResourceAsStream(REFERENCE_DDL)) {
            if (in == null) {
                throw new IllegalStateException("reference DDL not shipped");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static JdbcTemplate jdbc() {
        return new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    /** JPA context on the table, validated by Hibernate. */
    static ApplicationContextRunner jpa(String tableName) {
        createTable(tableName);
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        DataSourceAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class,
                        TransactionAutoConfiguration.class,
                        BootTechAccountJpaAutoConfiguration.class))
                .withPropertyValues(
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "boottech.account.jpa.table-name=" + tableName);
    }
}
