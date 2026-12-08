/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

import java.util.Map;

/** Input of {@link AccountService#createPending}. The user already exists, disabled, in the directory. */
public record CreateAccount(
        String userId, String email, String process, String organizationId, Map<String, String> context) {

    @Override
    public String toString() {
        return "CreateAccount[userId=" + userId + ", process=" + process + "]";
    }
}
