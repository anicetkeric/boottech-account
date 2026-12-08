/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.starter.BootTechAccountAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** boottech-web's @ValidPassword as the accept-invitation rule, opt-in by property. */
class ValidPasswordPolicyTest {

    private final ValidPasswordPolicy policy = new ValidPasswordPolicy(
            () -> Validation.buildDefaultValidatorFactory().getValidator());

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    BootTechAccountAutoConfiguration.class, BootTechAccountPasswordPolicyAutoConfiguration.class))
            .withUserConfiguration(WebTestProduct.class)
            .withPropertyValues(BootTechAccountWebAutoConfigurationTest.ACCOUNT);

    @Test
    void acceptsAPasswordOfTheRules() {
        assertThatNoException().isThrownBy(() -> policy.check("Sup3r-Secr!t"));
    }

    @Test
    void refusesAPasswordOutsideTheRules() {
        for (String weak : new String[] {"weakpassword", "Short1!", "NoDigits!!x", "", "Ab1!abcdefgh"}) {
            assertThatThrownBy(() -> policy.check(weak))
                    .as(weak)
                    .isInstanceOfSatisfying(
                            AccountException.class,
                            e -> assertThat(e.getCode()).isEqualTo(AccountErrorCode.INVALID_PASSWORD));
        }
    }

    @Test
    void theStarterRuleStaysTheDefault() {
        runner.run(context ->
                assertThat(context.getBean(PasswordPolicyPort.class)).isNotInstanceOf(ValidPasswordPolicy.class));
    }

    @Test
    void thePropertyEnablesIt() {
        runner.withPropertyValues("boottech.account.web.password-policy=valid-password")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .getBean(PasswordPolicyPort.class)
                        .isInstanceOf(ValidPasswordPolicy.class));
    }

    @Test
    void aProductRuleStillWins() {
        PasswordPolicyPort own = password -> {};
        runner.withPropertyValues("boottech.account.web.password-policy=valid-password")
                .withBean(PasswordPolicyPort.class, () -> own)
                .run(context ->
                        assertThat(context.getBean(PasswordPolicyPort.class)).isSameAs(own));
    }
}
