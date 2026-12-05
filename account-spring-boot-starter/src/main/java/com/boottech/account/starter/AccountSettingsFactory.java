/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import lombok.extern.slf4j.Slf4j;

import com.boottech.account.core.settings.AccountSettings;
import com.boottech.account.core.settings.AttemptPolicy;
import com.boottech.account.core.settings.ProcessSettings;
import com.boottech.account.core.settings.ResendPolicy;

/**
 * Builds {@link AccountSettings} from {@code boottech.account.*}. Every invalid value fails at startup, never at the
 * first request: missing signing key outside the {@code dev} profile, key shorter than 64 bytes, no process, a process
 * without {@code token-lifetime}.
 */
@Slf4j
final class AccountSettingsFactory {

    static final String DEV_PROFILE = "dev";
    private static final int EPHEMERAL_KEY_BYTES = 64;

    private AccountSettingsFactory() {}

    static AccountSettings create(AccountProperties properties, Environment environment) {
        String signingKey = properties.getSigningKey();
        if (signingKey == null || signingKey.isBlank()) {
            if (!environment.acceptsProfiles(Profiles.of(DEV_PROFILE))) {
                throw new IllegalStateException(AccountProperties.PREFIX + ".signing-key is required outside the '"
                        + DEV_PROFILE + "' profile");
            }
            LOGGER.warn(
                    "{}.signing-key is absent: an ephemeral key is used (dev profile), links do not survive a"
                            + " restart",
                    AccountProperties.PREFIX);
            signingKey = ephemeralKey();
        }
        if (properties.getProcesses().isEmpty()) {
            throw new IllegalStateException(
                    "At least one process must be configured under " + AccountProperties.PREFIX + ".processes");
        }
        Map<String, ProcessSettings> processes = new LinkedHashMap<>();
        properties.getProcesses().forEach((key, process) -> processes.put(key, toSettings(key, process)));

        AccountProperties.Resend resend = properties.getResend();
        AccountProperties.Attempts attempts = properties.getAttempts();
        try {
            return new AccountSettings(
                    signingKey,
                    properties.getPreviousSigningKey(),
                    processes,
                    new ResendPolicy(resend.getMaxPerWindow(), resend.getWindow(), resend.getLockDurations()),
                    new AttemptPolicy(attempts.getMaxFailed(), attempts.getLockDuration()));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Invalid " + AccountProperties.PREFIX + " configuration: " + e.getMessage());
        }
    }

    private static ProcessSettings toSettings(String key, AccountProperties.Process process) {
        try {
            return new ProcessSettings(process.getTokenLifetime(), process.getUnverifiedTtl());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(AccountProperties.PREFIX + ".processes." + key + ": " + e.getMessage());
        }
    }

    private static String ephemeralKey() {
        byte[] bytes = new byte[EPHEMERAL_KEY_BYTES];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
