/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.settings;

import java.time.Duration;

/**
 * Settings of one process key.
 *
 * @param tokenLifetime lifetime of the link token, required
 * @param unverifiedTtl age after which a pending record is cleaned up, required only for {@code cleanupPending}
 */
public record ProcessSettings(Duration tokenLifetime, Duration unverifiedTtl) {

    public ProcessSettings {
        if (tokenLifetime == null || tokenLifetime.isZero() || tokenLifetime.isNegative()) {
            throw new IllegalArgumentException("token-lifetime is required and must be positive");
        }
    }
}
