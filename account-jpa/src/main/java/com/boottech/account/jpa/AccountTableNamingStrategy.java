/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.util.Map;

import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.boot.model.naming.PhysicalNamingStrategy;
import org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl;
import org.hibernate.cfg.MappingSettings;
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment;
import org.springframework.beans.BeanUtils;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.util.ClassUtils;

/**
 * Renames the library's table to {@code boottech.account.jpa.table-name}: wraps the product's physical naming strategy
 * (whatever Spring Boot resolved) and changes only {@link AccountEntity#DEFAULT_TABLE}; every other name goes to the
 * product's strategy unchanged.
 */
final class AccountTableNamingStrategy implements PhysicalNamingStrategy {

    private final PhysicalNamingStrategy delegate;
    private final String tableName;

    AccountTableNamingStrategy(PhysicalNamingStrategy delegate, String tableName) {
        this.delegate = delegate;
        this.tableName = tableName;
    }

    /** Customizer that installs the wrapper over the strategy already in the Hibernate properties. */
    static HibernatePropertiesCustomizer customizer(String tableName) {
        return properties -> properties.put(
                MappingSettings.PHYSICAL_NAMING_STRATEGY,
                new AccountTableNamingStrategy(resolve(properties), tableName));
    }

    private static PhysicalNamingStrategy resolve(Map<String, Object> properties) {
        Object current = properties.get(MappingSettings.PHYSICAL_NAMING_STRATEGY);
        if (current instanceof PhysicalNamingStrategy strategy) {
            return strategy;
        }
        if (current instanceof Class<?> type) {
            return (PhysicalNamingStrategy) BeanUtils.instantiateClass(type);
        }
        if (current instanceof String name && !name.isBlank()) {
            Class<?> type = ClassUtils.resolveClassName(name, AccountTableNamingStrategy.class.getClassLoader());
            return (PhysicalNamingStrategy) BeanUtils.instantiateClass(type);
        }
        return new PhysicalNamingStrategySnakeCaseImpl();
    }

    @Override
    public Identifier toPhysicalTableName(Identifier name, JdbcEnvironment environment) {
        if (name != null && AccountEntity.DEFAULT_TABLE.equals(name.getText())) {
            return Identifier.toIdentifier(tableName, name.isQuoted());
        }
        return delegate.toPhysicalTableName(name, environment);
    }

    @Override
    public Identifier toPhysicalCatalogName(Identifier name, JdbcEnvironment environment) {
        return delegate.toPhysicalCatalogName(name, environment);
    }

    @Override
    public Identifier toPhysicalSchemaName(Identifier name, JdbcEnvironment environment) {
        return delegate.toPhysicalSchemaName(name, environment);
    }

    @Override
    public Identifier toPhysicalSequenceName(Identifier name, JdbcEnvironment environment) {
        return delegate.toPhysicalSequenceName(name, environment);
    }

    @Override
    public Identifier toPhysicalColumnName(Identifier name, JdbcEnvironment environment) {
        return delegate.toPhysicalColumnName(name, environment);
    }
}
