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
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;

import com.boottech.account.core.port.AccountTokenRepositoryPort;

/**
 * Registers {@link JpaAccountTokenRepository} when JPA is configured and the product declares no
 * {@link AccountTokenRepositoryPort} of its own.
 *
 * <p>The entity package {@code com.boottech.account.jpa} is added to the auto-configuration packages, so the default
 * entity scan finds {@link AccountVerificationEntity}. A product that declares {@code @EntityScan} must list that
 * package itself. The table comes from the Liquibase changelog
 * {@code db/changelog/boottech-account/account-changelog.xml}, included by the product.
 */
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration"
        })
@ConditionalOnClass(EntityManagerFactory.class)
@Import(AccountJpaAutoConfiguration.EntityPackage.class)
public class AccountJpaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(AccountTokenRepositoryPort.class)
    @ConditionalOnBean({EntityManagerFactory.class, PlatformTransactionManager.class})
    public AccountTokenRepositoryPort accountTokenRepository(
            EntityManagerFactory entityManagerFactory, PlatformTransactionManager transactionManager) {
        return new JpaAccountTokenRepository(
                SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory), transactionManager);
    }

    /** Adds the entity package to the auto-configuration packages. */
    static class EntityPackage implements ImportBeanDefinitionRegistrar {

        @Override
        public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            AutoConfigurationPackages.register(registry, AccountVerificationEntity.class.getPackageName());
        }
    }
}
