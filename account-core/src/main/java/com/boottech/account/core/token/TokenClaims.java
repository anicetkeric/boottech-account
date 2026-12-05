/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.token;

/** Validated claims of a link token. The nonce is a credential: it is never printed. */
public record TokenClaims(String userId, String nonce, String process) {

    @Override
    public String toString() {
        return "TokenClaims[process=" + process + "]";
    }
}
