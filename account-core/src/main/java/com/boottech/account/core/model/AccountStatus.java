/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

/** Lifecycle of an account record. Only two states exist: a record is created pending and becomes active once. */
public enum AccountStatus {
    PENDING_VERIFICATION,
    ACTIVE
}
