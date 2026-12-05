/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import java.util.UUID;

/** Source of link nonces (the {@code jti}). */
@FunctionalInterface
public interface NonceGenerator {

    String next();

    static NonceGenerator uuid() {
        return () -> UUID.randomUUID().toString();
    }
}
