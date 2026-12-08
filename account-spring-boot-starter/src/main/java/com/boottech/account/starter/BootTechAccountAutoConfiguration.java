/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.time.Clock;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;

import lombok.extern.slf4j.Slf4j;

import com.boottech.account.core.memory.InMemoryAttemptCounter;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.account.core.port.AccountTokenRepositoryPort;
import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.port.NonceGenerator;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;
import com.boottech.account.core.service.AccountService;
import com.boottech.account.core.settings.AccountSettings;
import com.boottech.account.core.token.VerificationTokenService;
import com.boottech.account.starter.event.CloudEventAccountEventPublisher;
import com.boottech.account.starter.iam.KeycloakUserDirectoryAdapter;
import com.boottech.account.starter.redis.RedisAttemptCounter;
import com.boottech.iam.port.UserIAMPort;

/**
 * Wires {@link AccountService} from {@code boottech.account.*}.
 *
 * <p>The product provides {@link AccountTokenRepositoryPort} (or {@code account-jpa}) and {@link VerificationMailPort}.
 * Every other port has a replaceable default: {@link TenantProvisioningPort} does nothing (logged), the Keycloak
 * directory when {@code boottech-iam} is configured, Redis counters when a {@link StringRedisTemplate} exists
 * (in-memory otherwise), a CloudEvents published as Spring {@code AccountCloudEvent}s, the minimal password rule, UUID
 * nonces and the system UTC clock. Every default is {@code @ConditionalOnMissingBean}.
 */
@Slf4j
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration",
            "com.boottech.iam.autoconfigure.BootTechIamAutoConfiguration"
        })
@EnableConfigurationProperties(AccountProperties.class)
public class BootTechAccountAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AccountSettings accountSettings(AccountProperties properties, Environment environment) {
        return AccountSettingsFactory.create(properties, environment);
    }

    @Bean
    @ConditionalOnMissingBean
    public VerificationTokenService accountVerificationTokenService(AccountSettings settings, Clock clock) {
        return new VerificationTokenService(settings, clock);
    }

    @Bean
    @ConditionalOnMissingBean
    public NonceGenerator accountNonceGenerator() {
        return NonceGenerator.uuid();
    }

    /**
     * Default for a product with nothing to provision after a verification: logs the record id only. A product that
     * provisions declares its own port (idempotent: the library never calls it twice for the same record).
     */
    @Bean
    @ConditionalOnMissingBean
    public TenantProvisioningPort accountNoProvisioning() {
        return account -> LOGGER.info("No provisioning after verification, recordId={}", account.id());
    }

    @Bean
    @ConditionalOnMissingBean
    public PasswordPolicyPort accountPasswordPolicy() {
        return PasswordPolicyPort.minimal();
    }

    /** Fallback when no Redis is available: counters are per node, not shared. */
    @Bean
    @ConditionalOnMissingBean
    public AttemptCounterPort accountAttemptCounter(Clock clock) {
        LOGGER.warn("No StringRedisTemplate: account counters are kept in memory, per node");
        return new InMemoryAttemptCounter(clock);
    }

    @Bean
    @ConditionalOnMissingBean
    public AccountEventPublisherPort accountEventPublisher(ApplicationEventPublisher publisher) {
        return new CloudEventAccountEventPublisher(publisher);
    }

    @Bean
    @ConditionalOnMissingBean
    public Clock accountClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    @SuppressWarnings("java:S107")
    public AccountService accountService(
            AccountTokenRepositoryPort repository,
            VerificationMailPort mailPort,
            TenantProvisioningPort provisioningPort,
            UserDirectoryPort directory,
            AttemptCounterPort counters,
            PasswordPolicyPort passwordPolicy,
            AccountEventPublisherPort events,
            VerificationTokenService tokens,
            AccountSettings settings,
            Clock clock,
            NonceGenerator nonces) {
        return new AccountService(
                repository,
                mailPort,
                provisioningPort,
                directory,
                counters,
                passwordPolicy,
                events,
                tokens,
                settings,
                clock,
                nonces);
    }

    /** Keycloak directory through {@code boottech-iam}. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(UserIAMPort.class)
    @ConditionalOnBean(UserIAMPort.class)
    static class KeycloakDirectoryConfiguration {

        @Bean
        @ConditionalOnMissingBean
        UserDirectoryPort accountUserDirectory(UserIAMPort users) {
            return new KeycloakUserDirectoryAdapter(users);
        }
    }

    /** Shared counters on Redis. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnBean(StringRedisTemplate.class)
    static class RedisCountersConfiguration {

        @Bean
        @ConditionalOnMissingBean
        AttemptCounterPort accountAttemptCounter(StringRedisTemplate redis, Clock clock, AccountProperties properties) {
            return new RedisAttemptCounter(
                    redis, clock, properties.getCounters().getKeyPrefix());
        }
    }
}
