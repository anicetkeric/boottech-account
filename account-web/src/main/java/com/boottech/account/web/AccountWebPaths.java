/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.util.List;

/**
 * The resolved paths of the three public routes, for the product's security configuration (permit-all list) so it does
 * not retype them.
 */
public final class AccountWebPaths {

    public static final String VERIFY_EMAIL = "/verify-email";
    public static final String RESEND_VERIFICATION = "/resend-verification";
    public static final String ACCEPT_INVITATION = "/accept-invitation";

    private final String basePath;

    public AccountWebPaths(String basePath) {
        this.basePath = basePath;
    }

    public String basePath() {
        return basePath;
    }

    public String verifyEmail() {
        return basePath + VERIFY_EMAIL;
    }

    public String resendVerification() {
        return basePath + RESEND_VERIFICATION;
    }

    public String acceptInvitation() {
        return basePath + ACCEPT_INVITATION;
    }

    /** The three paths, for a permit-all list. */
    public List<String> all() {
        return List.of(verifyEmail(), resendVerification(), acceptInvitation());
    }

    /** {@link #all()} as an array, for {@code requestMatchers(String...)}. */
    public String[] toArray() {
        return all().toArray(String[]::new);
    }

    @Override
    public String toString() {
        return "AccountWebPaths" + all();
    }
}
