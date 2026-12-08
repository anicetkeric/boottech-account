/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

import java.util.UUID;

/** A freshly issued link token. The token is a credential: it is never printed. */
public record IssuedLink(UUID recordId, String token) {

    @Override
    public String toString() {
        return "IssuedLink[recordId=" + recordId + "]";
    }
}
