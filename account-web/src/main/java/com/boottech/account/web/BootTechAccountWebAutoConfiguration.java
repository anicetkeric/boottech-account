/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.DispatcherServlet;

import com.boottech.account.core.service.AccountService;
import com.boottech.account.core.settings.AccountSettings;
import com.boottech.account.starter.BootTechAccountAutoConfiguration;
import com.boottech.web.annotation.ApiController;

/**
 * Registers the three public routes only when {@code boottech.account.web.enabled=true} (rule 13). Fails at startup
 * when enabled without a valid {@code base-path}, or with a {@code verify-process} / {@code accept-process} that is not
 * a configured process.
 */
@AutoConfiguration(after = BootTechAccountAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({ApiController.class, DispatcherServlet.class})
@ConditionalOnProperty(prefix = AccountWebProperties.PREFIX, name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AccountWebProperties.class)
public class BootTechAccountWebAutoConfiguration {

    @Bean
    public AccountWebPaths accountWebPaths(AccountWebProperties properties, AccountSettings settings) {
        String basePath = properties.getBasePath();
        if (basePath == null || basePath.isBlank()) {
            throw new IllegalStateException(AccountWebProperties.PREFIX + ".base-path is required when "
                    + AccountWebProperties.PREFIX + ".enabled=true");
        }
        if (!basePath.startsWith("/") || basePath.endsWith("/") || basePath.contains("{")) {
            throw new IllegalStateException(AccountWebProperties.PREFIX
                    + ".base-path must start with '/', not end with '/' and hold no variable");
        }
        requireProcess(settings, properties.getVerifyProcess(), "verify-process");
        requireProcess(settings, properties.getAcceptProcess(), "accept-process");
        return new AccountWebPaths(basePath);
    }

    @Bean
    public AccountVerificationController accountVerificationController(
            AccountService accounts,
            AccountWebProperties properties,
            AccountWebPaths paths,
            ObjectProvider<Clock> clock) {
        return new AccountVerificationController(accounts, properties, clock.getIfAvailable(Clock::systemUTC));
    }

    private static void requireProcess(AccountSettings settings, String process, String name) {
        if (!settings.knowsProcess(process)) {
            throw new IllegalStateException(AccountWebProperties.PREFIX + "." + name
                    + " must name a process configured under boottech.account.processes");
        }
    }
}
