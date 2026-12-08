/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.iam;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.core.exceptions.ResourceNotFoundException;
import com.boottech.iam.model.UserIAM;
import com.boottech.iam.port.UserIAMPort;

/** {@link UserDirectoryPort} on Keycloak through {@code boottech-iam} {@link UserIAMPort}. */
public class KeycloakUserDirectoryAdapter implements UserDirectoryPort {

    /** Keycloak user attribute holding the preferred language. */
    static final String LOCALE_ATTRIBUTE = "locale";

    private final UserIAMPort users;

    public KeycloakUserDirectoryAdapter(UserIAMPort users) {
        this.users = users;
    }

    @Override
    public AccountUser getUser(String userId) {
        UserIAM user = users.getById(userId);
        return new AccountUser(
                user.id(),
                user.email(),
                user.firstName(),
                locale(user.attributes()),
                Boolean.TRUE.equals(user.enabled()));
    }

    /** boottech-iam throws {@link ResourceNotFoundException} for a missing user; any other failure propagates. */
    @Override
    public Optional<AccountUser> findUser(String userId) {
        try {
            return Optional.of(getUser(userId));
        } catch (ResourceNotFoundException e) {
            return Optional.empty();
        }
    }

    @Override
    public void setPassword(String userId, String newPassword) {
        users.resetPassword(userId, newPassword, false);
    }

    @Override
    public void enableAndVerifyEmail(String userId) {
        users.enableUserAndVerifyEmail(userId);
    }

    @Override
    public void delete(String userId) {
        try {
            users.deleteUser(userId);
        } catch (RuntimeException e) {
            // boottech-iam turns a Keycloak 404 into a plain exception: re-check, a user already gone is a success.
            boolean gone;
            try {
                gone = findUser(userId).isEmpty();
            } catch (RuntimeException lookup) {
                e.addSuppressed(lookup);
                throw e;
            }
            if (!gone) {
                throw e;
            }
        }
    }

    private static String locale(Map<String, List<String>> attributes) {
        if (attributes == null) {
            return null;
        }
        List<String> values = attributes.get(LOCALE_ATTRIBUTE);
        return values == null || values.isEmpty() ? null : values.getFirst();
    }
}
