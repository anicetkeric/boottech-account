/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.starter.BootTechAccountAutoConfiguration;
import com.boottech.web.annotation.ValidPassword;

/**
 * Replaces the starter's minimal password rule by {@link ValidPasswordPolicy} when
 * {@code boottech.account.web.password-policy=valid-password}. Runs before the starter so its
 * {@code @ConditionalOnMissingBean} default steps aside; a product's own {@link PasswordPolicyPort} still wins.
 */
@AutoConfiguration(before = BootTechAccountAutoConfiguration.class)
@ConditionalOnClass({ValidPassword.class, Validator.class})
@ConditionalOnProperty(prefix = AccountWebProperties.PREFIX, name = "password-policy", havingValue = "valid-password")
public class BootTechAccountPasswordPolicyAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public PasswordPolicyPort accountValidPasswordPolicy(ObjectProvider<Validator> validator) {
        return new ValidPasswordPolicy(() -> validator.getIfAvailable(
                () -> Validation.buildDefaultValidatorFactory().getValidator()));
    }
}
