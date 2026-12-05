/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.settings;

import java.time.Duration;

/**
 * Failed-attempt limit of {@code acceptInvitation}: {@code maxFailed} failures lock the subject for
 * {@code lockDuration}.
 */
public record AttemptPolicy(int maxFailed, Duration lockDuration) {

    public AttemptPolicy {
        if (maxFailed < 1 || lockDuration == null) {
            throw new IllegalArgumentException("Invalid attempt policy");
        }
    }

    public static AttemptPolicy defaults() {
        return new AttemptPolicy(5, Duration.ofMinutes(15));
    }
}
