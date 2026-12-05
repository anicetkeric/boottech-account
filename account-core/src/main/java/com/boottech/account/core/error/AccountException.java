/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.error;

import java.time.Instant;

/** Business refusal. The message is the code name only: it never holds a token, a password or an email. */
public class AccountException extends RuntimeException {

    private final AccountErrorCode code;
    private final Instant lockedUntil;

    public AccountException(AccountErrorCode code) {
        this(code, null, null);
    }

    public AccountException(AccountErrorCode code, Instant lockedUntil) {
        this(code, lockedUntil, null);
    }

    public AccountException(AccountErrorCode code, Instant lockedUntil, Throwable cause) {
        super(code.name(), cause);
        this.code = code;
        this.lockedUntil = lockedUntil;
    }

    public AccountErrorCode getCode() {
        return code;
    }

    /** End of the lock, only for {@code LOCKED} and {@code TOO_MANY_ATTEMPTS}. */
    public Instant getLockedUntil() {
        return lockedUntil;
    }
}
