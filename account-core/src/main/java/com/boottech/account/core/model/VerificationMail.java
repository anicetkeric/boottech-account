/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

import java.util.UUID;

/** What the product needs to send a verification (owner) or invitation link. The product builds the URL. */
public record VerificationMail(
        UUID recordId, String userId, String process, String email, String recipientName, String locale, String token) {

    @Override
    public String toString() {
        return "VerificationMail[recordId=" + recordId + ", process=" + process + "]";
    }
}
