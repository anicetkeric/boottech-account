/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.error;

/** Library error codes. The library names no HTTP status and no message key: the product maps them. */
public enum AccountErrorCode {
    TOKEN_INVALID,
    NOT_FOUND,
    INVALID_STATE,
    LOCKED,
    TOO_MANY_ATTEMPTS,
    SEND_FAILED,
    ALREADY_VERIFIED,
    INVALID_PASSWORD
}
