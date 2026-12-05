/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;

import lombok.extern.slf4j.Slf4j;

import com.boottech.account.core.AccountService;
import com.boottech.account.core.AccountSettings;
import com.boottech.account.core.memory.InMemoryAttemptCounter;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.account.core.port.AccountTokenRepositoryPort;
import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.port.NonceGenerator;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;
import com.boottech.account.core.token.VerificationTokenService;
import com.boottech.account.starter.event.RedisCloudEventPublisher;
import com.boottech.account.starter.event.SpringAccountEventPublisher;
import com.boottech.account.starter.iam.KeycloakUserDirectoryAdapter;
import com.boottech.account.starter.redis.RedisAttemptCounter;
import com.boottech.event.CloudEventHelper;
import com.boottech.iam.port.UserIAMPort;

/**
 * Wires {@link AccountService} from {@code boottech.account.*}.
 *
 * <p>The product provides {@link AccountTokenRepositoryPort} (or {@code account-jpa}), {@link VerificationMailPort} and
 * {@link TenantProvisioningPort}. Every other port has a replaceable default: the Keycloak directory when
 * {@code boottech-iam} is configured, Redis counters when a {@link StringRedisTemplate} exists (in-memory otherwise), a
 * CloudEvents Redis publisher when {@code boottech.account.events.channel} is set (Spring events otherwise), the
 * minimal password rule, UUID nonces and the system UTC clock (or the product's {@link Clock} bean).
 */
@Slf4j
@AutoConfiguration(
        afterName = {
            "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration",
            "com.boottech.iam.autoconfigure.BootTechIamAutoConfiguration"
        })
@EnableConfigurationProperties(AccountProperties.class)
public class AccountAutoConfiguration {

    static final String EVENTS_CHANNEL = AccountProperties.PREFIX + ".events.channel";

    @Bean
    @ConditionalOnMissingBean
    public AccountSettings accountSettings(AccountProperties properties, Environment environment) {
        return AccountSettingsFactory.create(properties, environment);
    }

    @Bean
    @ConditionalOnMissingBean
    public VerificationTokenService accountVerificationTokenService(
            AccountSettings settings, ObjectProvider<Clock> clock) {
        return new VerificationTokenService(settings, clockOf(clock));
    }

    @Bean
    @ConditionalOnMissingBean
    public NonceGenerator accountNonceGenerator() {
        return NonceGenerator.uuid();
    }

    @Bean
    @ConditionalOnMissingBean
    public PasswordPolicyPort accountPasswordPolicy() {
        return PasswordPolicyPort.minimal();
    }

    /** Fallback when no Redis is available: counters are per node, not shared. */
    @Bean
    @ConditionalOnMissingBean
    public AttemptCounterPort accountAttemptCounter(ObjectProvider<Clock> clock) {
        LOGGER.warn("No StringRedisTemplate: account counters are kept in memory, per node");
        return new InMemoryAttemptCounter(clockOf(clock));
    }

    /** Fallback when no Redis channel is configured: in-process Spring events. */
    @Bean
    @ConditionalOnMissingBean
    public AccountEventPublisherPort accountEventPublisher(
            ApplicationEventPublisher publisher, AccountProperties properties) {
        String channel = properties.getEvents().getChannel();
        if (channel != null && !channel.isBlank()) {
            throw new IllegalStateException(EVENTS_CHANNEL
                    + " is set but no StringRedisTemplate bean or boottech-event-bus is available to publish on it");
        }
        return new SpringAccountEventPublisher(publisher);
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
            ObjectProvider<Clock> clock,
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
                clockOf(clock),
                nonces);
    }

    private static Clock clockOf(ObjectProvider<Clock> clock) {
        return clock.getIfAvailable(Clock::systemUTC);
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
        AttemptCounterPort accountAttemptCounter(
                StringRedisTemplate redis, ObjectProvider<Clock> clock, AccountProperties properties) {
            return new RedisAttemptCounter(
                    redis, clockOf(clock), properties.getCounters().getKeyPrefix());
        }
    }

    /** CloudEvents on the configured Redis channel. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({StringRedisTemplate.class, CloudEventHelper.class})
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnProperty(name = EVENTS_CHANNEL)
    static class RedisEventsConfiguration {

        @Bean
        @ConditionalOnMissingBean
        AccountEventPublisherPort accountEventPublisher(
                StringRedisTemplate redis, AccountProperties properties, ApplicationEventPublisher publisher) {
            return new RedisCloudEventPublisher(
                    redis,
                    properties.getEvents().getChannel(),
                    properties.getEvents().getSource(),
                    publisher);
        }
    }
}
