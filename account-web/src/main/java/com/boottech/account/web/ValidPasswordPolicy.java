/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.util.function.Supplier;

import jakarta.validation.Validator;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.web.annotation.ValidPassword;

/**
 * The password rule of boottech-web's {@link ValidPassword} (passay rules of {@code PasswordConstraintValidator}), run
 * through the bean validator so the rules are never copied. A refusal is {@code INVALID_PASSWORD}, answered by
 * {@code accept-invitation} as a 400 field error on {@code newPassword}. Enabled by
 * {@code boottech.account.web.password-policy=valid-password}.
 */
public class ValidPasswordPolicy implements PasswordPolicyPort {

    private final Supplier<Validator> validator;

    /** @param validator resolved at the first check, so the product's validator bean may be created later */
    public ValidPasswordPolicy(Supplier<Validator> validator) {
        this.validator = validator;
    }

    @Override
    public void check(String password) {
        if (!validator
                .get()
                .validateValue(Candidate.class, "password", password)
                .isEmpty()) {
            throw new AccountException(AccountErrorCode.INVALID_PASSWORD);
        }
    }

    /** Carrier of the constraint. */
    record Candidate(@ValidPassword String password) {}
}
