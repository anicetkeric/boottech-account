/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

import java.util.UUID;

/** What the product needs to send the welcome email once the account is active. */
public record WelcomeMail(
        UUID recordId, String userId, String process, String email, String recipientName, String locale) {

    @Override
    public String toString() {
        return "WelcomeMail[recordId=" + recordId + ", process=" + process + "]";
    }
}
