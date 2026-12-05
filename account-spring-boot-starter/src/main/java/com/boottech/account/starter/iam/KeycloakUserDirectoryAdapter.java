/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.iam;

import java.util.List;
import java.util.Map;

import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.port.UserDirectoryPort;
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
        users.deleteUser(userId);
    }

    private static String locale(Map<String, List<String>> attributes) {
        if (attributes == null) {
            return null;
        }
        List<String> values = attributes.get(LOCALE_ATTRIBUTE);
        return values == null || values.isEmpty() ? null : values.getFirst();
    }
}
