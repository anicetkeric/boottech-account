/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationListener;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.boottech.account.core.AccountService;
import com.boottech.account.core.AccountSettings;
import com.boottech.account.core.CreateAccount;
import com.boottech.account.core.IssuedLink;
import com.boottech.account.core.VerifyResult;
import com.boottech.account.core.memory.InMemoryAttemptCounter;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.starter.event.AccountApplicationEvent;
import com.boottech.account.starter.event.AccountEventTypes;
import com.boottech.account.starter.event.RedisCloudEventPublisher;
import com.boottech.account.starter.event.SpringAccountEventPublisher;
import com.boottech.account.starter.iam.KeycloakUserDirectoryAdapter;
import com.boottech.account.starter.redis.RedisAttemptCounter;
import com.boottech.iam.port.UserIAMPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** boottech-account section 2.5 and rules 3 and 6: configuration, defaults and startup failures. */
class AccountAutoConfigurationTest {

    static final String KEY = "k".repeat(64);
    static final String PROCESS = "OWNER";

    private final ApplicationContextRunner product = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AccountAutoConfiguration.class))
            .withBean(ProductPorts.Repository.class)
            .withBean(ProductPorts.Mail.class)
            .withBean(ProductPorts.Provisioning.class);

    private final ApplicationContextRunner configured = product.withBean(ProductPorts.Directory.class)
            .withPropertyValues(
                    "boottech.account.signing-key=" + KEY, "boottech.account.processes.OWNER.token-lifetime=1h");

    @Test
    void wiresTheServiceWithTheDefaultAdapters() {
        configured.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(AccountService.class);
            assertThat(context.getBean(AttemptCounterPort.class)).isInstanceOf(InMemoryAttemptCounter.class);
            assertThat(context.getBean(AccountEventPublisherPort.class))
                    .isInstanceOf(SpringAccountEventPublisher.class);
            assertThat(context).hasSingleBean(PasswordPolicyPort.class);
        });
    }

    @Test
    void bindsTheProcessesAndTheLimitsWithTheirDefaults() {
        configured
                .withPropertyValues(
                        "boottech.account.processes.INVITE.token-lifetime=72h",
                        "boottech.account.processes.INVITE.unverified-ttl=7d",
                        "boottech.account.resend.max-per-window=3")
                .run(context -> {
                    AccountSettings settings = context.getBean(AccountSettings.class);
                    assertThat(settings.process(PROCESS).tokenLifetime()).isEqualTo(Duration.ofHours(1));
                    assertThat(settings.process("INVITE").tokenLifetime()).isEqualTo(Duration.ofHours(72));
                    assertThat(settings.process("INVITE").unverifiedTtl()).isEqualTo(Duration.ofDays(7));
                    assertThat(settings.resend().maxPerWindow()).isEqualTo(3);
                    assertThat(settings.resend().window()).isEqualTo(Duration.ofHours(1));
                    assertThat(settings.resend().lockDurations())
                            .containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15));
                    assertThat(settings.attempts().maxFailed()).isEqualTo(5);
                    assertThat(settings.attempts().lockDuration()).isEqualTo(Duration.ofMinutes(15));
                });
    }

    @Test
    void failsToStartWithoutSigningKeyOutsideDev() {
        product.withBean(ProductPorts.Directory.class)
                .withPropertyValues("boottech.account.processes.OWNER.token-lifetime=1h")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("signing-key is required"));
    }

    @Test
    void startsWithAnEphemeralKeyInDev() {
        product.withBean(ProductPorts.Directory.class)
                .withPropertyValues("spring.profiles.active=dev", "boottech.account.processes.OWNER.token-lifetime=1h")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(AccountService.class));
    }

    @Test
    void failsToStartWithAShortKey() {
        configured
                .withPropertyValues("boottech.account.signing-key=short")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("at least 64 bytes")
                        .hasMessageNotContaining("short"));
    }

    @Test
    void failsToStartWithoutProcessOrWithoutTokenLifetime() {
        product.withBean(ProductPorts.Directory.class)
                .withPropertyValues("boottech.account.signing-key=" + KEY)
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("At least one process"));
        configured
                .withPropertyValues("boottech.account.processes.INVITE.unverified-ttl=7d")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("processes.INVITE")
                        .hasMessageContaining("token-lifetime"));
    }

    @Test
    void failsToStartWithoutDirectory() {
        product.withPropertyValues(
                        "boottech.account.signing-key=" + KEY, "boottech.account.processes.OWNER.token-lifetime=1h")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void usesKeycloakWhenUserIamPortExists() {
        product.withBean(UserIAMPort.class, () -> mock(UserIAMPort.class))
                .withPropertyValues(
                        "boottech.account.signing-key=" + KEY, "boottech.account.processes.OWNER.token-lifetime=1h")
                .run(context -> assertThat(context.getBean(UserDirectoryPort.class))
                        .isInstanceOf(KeycloakUserDirectoryAdapter.class));
    }

    @Test
    void productDirectoryWinsOverKeycloak() {
        configured
                .withBean(UserIAMPort.class, () -> mock(UserIAMPort.class))
                .run(context -> assertThat(context.getBean(UserDirectoryPort.class))
                        .isInstanceOf(ProductPorts.Directory.class));
    }

    @Test
    void usesRedisCountersWhenARedisTemplateExists() {
        configured
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .run(context -> {
                    assertThat(context.getBean(AttemptCounterPort.class)).isInstanceOf(RedisAttemptCounter.class);
                    assertThat(context.getBean(AccountEventPublisherPort.class))
                            .isInstanceOf(SpringAccountEventPublisher.class);
                });
    }

    @Test
    void publishesCloudEventsWhenAChannelIsConfigured() {
        configured
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withPropertyValues("boottech.account.events.channel=account-events")
                .run(context -> assertThat(context.getBean(AccountEventPublisherPort.class))
                        .isInstanceOf(RedisCloudEventPublisher.class));
    }

    @Test
    void failsToStartWhenAChannelIsConfiguredWithoutRedis() {
        configured
                .withPropertyValues("boottech.account.events.channel=account-events")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("events.channel"));
    }

    @Test
    void productBeansReplaceTheDefaults() {
        PasswordPolicyPort policy = password -> {};
        configured
                .withBean(PasswordPolicyPort.class, () -> policy)
                .run(context ->
                        assertThat(context.getBean(PasswordPolicyPort.class)).isSameAs(policy));
    }

    @Test
    void verifiesEndToEndAndPublishesASpringEvent() {
        List<AccountApplicationEvent> received = new ArrayList<>();
        configured
                .withBean(
                        "listener",
                        ApplicationListener.class,
                        () -> ApplicationListener.forPayload((AccountApplicationEvent event) -> received.add(event)))
                .run(context -> {
                    AccountService service = context.getBean(AccountService.class);
                    IssuedLink link = service.createPending(
                            new CreateAccount("u1", "ana@example.com", PROCESS, "org-1", Map.of("k", "v")));
                    service.deliver(link);

                    assertThat(service.verify(link.token(), PROCESS)).isEqualTo(VerifyResult.VERIFIED);
                    assertThat(service.verify(link.token(), PROCESS)).isEqualTo(VerifyResult.ALREADY_VERIFIED);
                    assertThat(context.getBean(ProductPorts.Directory.class).enabled)
                            .containsExactly("u1");
                    assertThat(context.getBean(ProductPorts.Provisioning.class).done)
                            .hasSize(1);
                    assertThat(received).singleElement().satisfies(event -> {
                        assertThat(event.type()).isEqualTo(AccountEventTypes.ACCOUNT_VERIFIED);
                        assertThat(event.payload().process()).isEqualTo(PROCESS);
                        assertThat(event.payload().organizationId()).isEqualTo("org-1");
                    });
                });
    }
}
