/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

/** The user as the directory (Keycloak) knows it. Never logged. */
public record AccountUser(String id, String email, String firstName, String locale, boolean enabled) {

    @Override
    public String toString() {
        return "AccountUser[id=" + id + "]";
    }
}
