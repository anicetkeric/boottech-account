/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import java.util.Optional;

import com.boottech.account.core.model.AccountUser;

/** The user directory (Keycloak). */
public interface UserDirectoryPort {

    AccountUser getUser(String userId);

    /**
     * Typed "not found" signal: empty when the directory definitely has no such user, an exception for any other
     * failure (a transient error must never read as "gone"). The default suits a {@link #getUser} that returns null for
     * a missing user; an adapter whose {@code getUser} throws its own not-found must override it.
     */
    default Optional<AccountUser> findUser(String userId) {
        return Optional.ofNullable(getUser(userId));
    }

    void setPassword(String userId, String newPassword);

    void enableAndVerifyEmail(String userId);

    /** Deletes the user. A user that is already gone counts as success: no exception. Any other failure propagates. */
    void delete(String userId);
}
