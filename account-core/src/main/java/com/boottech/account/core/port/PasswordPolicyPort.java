/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;

/** Password rule. Throws {@code AccountException(INVALID_PASSWORD)} when refused. */
public interface PasswordPolicyPort {

    int DEFAULT_MIN_LENGTH = 8;

    void check(String password);

    /** Library default: not blank, at least 8 characters. */
    static PasswordPolicyPort minimal() {
        return password -> {
            if (password == null || password.isBlank() || password.length() < DEFAULT_MIN_LENGTH) {
                throw new AccountException(AccountErrorCode.INVALID_PASSWORD);
            }
        };
    }
}
