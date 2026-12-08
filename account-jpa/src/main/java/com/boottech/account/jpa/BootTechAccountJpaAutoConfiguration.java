/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;

import com.boottech.account.core.port.AccountTokenRepositoryPort;

/**
 * Registers {@link JpaAccountTokenRepositoryAdapter} when JPA is configured and the product declares no
 * {@link AccountTokenRepositoryPort} of its own.
 *
 * <p>The entity package {@code com.boottech.account.jpa} is added to the auto-configuration packages, so the default
 * entity scan finds {@link AccountEntity}. A product that declares {@code @EntityScan} must list that package itself.
 * The library runs no migration: the product creates the table from the reference DDL
 * {@code ddl/account-verification-reference.sql}, named by {@code boottech.account.jpa.table-name}.
 */
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration"
        })
@ConditionalOnClass(EntityManagerFactory.class)
@Import(BootTechAccountJpaAutoConfiguration.EntityPackage.class)
@EnableConfigurationProperties(AccountJpaProperties.class)
public class BootTechAccountJpaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(AccountTokenRepositoryPort.class)
    @ConditionalOnBean({EntityManagerFactory.class, PlatformTransactionManager.class})
    public AccountTokenRepositoryPort accountTokenRepository(
            EntityManagerFactory entityManagerFactory, PlatformTransactionManager transactionManager) {
        return new JpaAccountTokenRepositoryAdapter(
                SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory), transactionManager);
    }

    /** Renames the table when {@code boottech.account.jpa.table-name} is not the default. */
    @Bean
    @ConditionalOnExpression("!'${boottech.account.jpa.table-name:" + AccountEntity.DEFAULT_TABLE + "}'.equals('"
            + AccountEntity.DEFAULT_TABLE + "')")
    public HibernatePropertiesCustomizer accountTableNameCustomizer(AccountJpaProperties properties) {
        return AccountTableNamingStrategy.customizer(properties.getTableName());
    }

    /** Adds the entity package to the auto-configuration packages. */
    static class EntityPackage implements ImportBeanDefinitionRegistrar {

        @Override
        public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            AutoConfigurationPackages.register(registry, AccountEntity.class.getPackageName());
        }
    }
}
