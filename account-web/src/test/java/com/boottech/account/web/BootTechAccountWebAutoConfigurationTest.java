/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.boottech.account.starter.BootTechAccountAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/** Rule 13 and D16: the routes exist only when enabled, and an invalid web configuration fails at startup. */
class BootTechAccountWebAutoConfigurationTest {

    static final String[] ACCOUNT = {
        "boottech.account.signing-key=" + "k".repeat(64),
        "boottech.account.processes.OWNER.token-lifetime=1h",
        "boottech.account.processes.INVITE.token-lifetime=72h"
    };

    private final WebApplicationContextRunner web = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    BootTechAccountAutoConfiguration.class, BootTechAccountWebAutoConfiguration.class))
            .withUserConfiguration(WebTestProduct.class)
            .withPropertyValues(ACCOUNT);

    private static final String[] ENABLED = {
        "boottech.account.web.enabled=true",
        "boottech.account.web.base-path=/accounts",
        "boottech.account.web.verify-process=OWNER",
        "boottech.account.web.accept-process=INVITE"
    };

    @Test
    void noRouteUnlessEnabled() {
        web.run(context -> assertThat(context)
                .hasNotFailed()
                .doesNotHaveBean(AccountVerificationController.class)
                .doesNotHaveBean(AccountWebPaths.class));
    }

    @Test
    void noRouteOutsideAServletApplication() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        BootTechAccountAutoConfiguration.class, BootTechAccountWebAutoConfiguration.class))
                .withUserConfiguration(WebTestProduct.class)
                .withPropertyValues(ACCOUNT)
                .withPropertyValues(ENABLED)
                .run(context -> assertThat(context).doesNotHaveBean(AccountVerificationController.class));
    }

    @Test
    void exposesTheResolvedPaths() {
        web.withPropertyValues(ENABLED).run(context -> {
            assertThat(context).hasSingleBean(AccountVerificationController.class);
            AccountWebPaths paths = context.getBean(AccountWebPaths.class);
            assertThat(paths.all())
                    .containsExactly(
                            "/accounts/verify-email", "/accounts/resend-verification", "/accounts/accept-invitation");
            assertThat(paths.toArray()).hasSize(3);
        });
    }

    @Test
    void failsWhenEnabledWithoutBasePath() {
        web.withPropertyValues(
                        "boottech.account.web.enabled=true",
                        "boottech.account.web.verify-process=OWNER",
                        "boottech.account.web.accept-process=INVITE")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("base-path is required"));
    }

    @Test
    void failsWithAMalformedBasePath() {
        web.withPropertyValues(ENABLED)
                .withPropertyValues("boottech.account.web.base-path=/accounts/")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("base-path must start with '/'"));
        web.withPropertyValues(ENABLED)
                .withPropertyValues("boottech.account.web.base-path=accounts")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWithAnUnknownOrMissingProcess() {
        web.withPropertyValues(ENABLED)
                .withPropertyValues("boottech.account.web.verify-process=SIGNUP")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("verify-process"));
        web.withPropertyValues(ENABLED)
                .withPropertyValues("boottech.account.web.accept-process=")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("accept-process"));
    }
}
