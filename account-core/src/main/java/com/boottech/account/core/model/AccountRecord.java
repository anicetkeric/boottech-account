/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The verification record of one user. The clear email is never stored: only its hash.
 *
 * @param userId token subject, unique
 * @param emailHash SHA-256 hex of the trimmed, lower-cased email, unique
 * @param process open key of the flow (no business default)
 * @param organizationId generic organization of the user, may be null
 * @param nonceHash SHA-256 hex of the {@code jti} of the last link sent
 * @param context opaque product data
 */
public record AccountRecord(
        UUID id,
        String userId,
        String emailHash,
        String process,
        String organizationId,
        AccountStatus status,
        String nonceHash,
        Instant lastSentAt,
        int resendCount,
        Instant createdAt,
        Instant updatedAt,
        long version,
        Map<String, String> context) {

    public AccountRecord {
        context = context == null ? Map.of() : Map.copyOf(context);
    }

    public AccountRecord withActive(Instant now) {
        return new AccountRecord(
                id,
                userId,
                emailHash,
                process,
                organizationId,
                AccountStatus.ACTIVE,
                nonceHash,
                lastSentAt,
                resendCount,
                createdAt,
                now,
                version,
                context);
    }

    public AccountRecord withNewLink(String newNonceHash, Instant now) {
        return new AccountRecord(
                id,
                userId,
                emailHash,
                process,
                organizationId,
                status,
                newNonceHash,
                now,
                resendCount + 1,
                createdAt,
                now,
                version,
                context);
    }

    @Override
    public String toString() {
        return "AccountRecord[id=" + id + ", process=" + process + ", status=" + status + "]";
    }
}
