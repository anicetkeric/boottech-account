/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.settings;

import java.time.Duration;
import java.util.List;

/**
 * Resend limits.
 *
 * @param maxPerWindow resends allowed in a window; the next request is the first refused
 * @param window rolling window length
 * @param lockDurations successive lock durations; the last one repeats for every later lock
 */
public record ResendPolicy(int maxPerWindow, Duration window, List<Duration> lockDurations) {

    public ResendPolicy {
        if (maxPerWindow < 1 || window == null || lockDurations == null || lockDurations.isEmpty()) {
            throw new IllegalArgumentException("Invalid resend policy");
        }
        lockDurations = List.copyOf(lockDurations);
    }

    public static ResendPolicy defaults() {
        return new ResendPolicy(
                5, Duration.ofHours(1), List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15)));
    }
}
