/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import com.boottech.account.core.model.AccountUser;

/** The user directory (Keycloak). */
public interface UserDirectoryPort {

    AccountUser getUser(String userId);

    void setPassword(String userId, String newPassword);

    void enableAndVerifyEmail(String userId);

    void delete(String userId);
}
