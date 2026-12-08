/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Getter;
import lombok.Setter;

/** {@code boottech.account.web.*}. The routes exist only when {@code enabled=true}. */
@Getter
@Setter
@ConfigurationProperties(prefix = AccountWebProperties.PREFIX)
public class AccountWebProperties {

    public static final String PREFIX = "boottech.account.web";

    /** Registers the three public routes. */
    private boolean enabled;

    /** Path prefix of the routes, required when enabled (GAMOS: {@code /accounts}). */
    private String basePath;

    /** Process key expected by {@code verify-email} (GAMOS: {@code OWNER_REGISTRATION}). */
    private String verifyProcess;

    /** Process key expected by {@code accept-invitation} (GAMOS: {@code USER_INVITATION}). */
    private String acceptProcess;
}
