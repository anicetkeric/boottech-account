/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.settings;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Plain settings of the library (the starter binds them from {@code boottech.account.*}).
 *
 * @param signingKey HS512 key, at least 64 bytes
 * @param previousSigningKey accepted for validation only, may be null
 * @param processes settings per process key; an unknown key is refused
 */
public record AccountSettings(
        String signingKey,
        String previousSigningKey,
        Map<String, ProcessSettings> processes,
        ResendPolicy resend,
        AttemptPolicy attempts) {

    public static final int MIN_KEY_BYTES = 64;

    public AccountSettings {
        requireKey(signingKey, "signing-key");
        if (previousSigningKey != null && !previousSigningKey.isBlank()) {
            requireKey(previousSigningKey, "previous-signing-key");
        } else {
            previousSigningKey = null;
        }
        if (processes == null || processes.isEmpty()) {
            throw new IllegalArgumentException("At least one process must be configured");
        }
        processes = Map.copyOf(processes);
        resend = resend == null ? ResendPolicy.defaults() : resend;
        attempts = attempts == null ? AttemptPolicy.defaults() : attempts;
    }

    public ProcessSettings process(String key) {
        ProcessSettings settings = key == null ? null : processes.get(key);
        if (settings == null) {
            throw new IllegalArgumentException("Unknown process");
        }
        return settings;
    }

    public boolean knowsProcess(String key) {
        return key != null && processes.containsKey(key);
    }

    private static void requireKey(String key, String name) {
        if (key == null || key.getBytes(StandardCharsets.UTF_8).length < MIN_KEY_BYTES) {
            throw new IllegalArgumentException(name + " must be at least " + MIN_KEY_BYTES + " bytes");
        }
    }

    @Override
    public String toString() {
        return "AccountSettings[processes=" + processes.keySet() + "]";
    }
}
