/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.boottech.account.core.error.AccountException;
import com.boottech.core.constant.MessageConstants;
import com.boottech.core.exceptions.BadRequestException;
import com.boottech.core.exceptions.ExternalServiceException;
import com.boottech.core.exceptions.ServiceException;
import com.boottech.core.exceptions.TooManyRequestsException;

/**
 * Maps a library refusal to the {@code boottech-core} exception the product's {@code BaseControllerAdvice} renders,
 * with the {@code MessageConstants} code of account-verification section 9. No argument ever holds a token or an email.
 */
final class AccountErrorTranslator {

    private AccountErrorTranslator() {}

    static ServiceException translate(AccountException e, Clock clock) {
        return switch (e.getCode()) {
            case TOKEN_INVALID -> new BadRequestException(MessageConstants.ERROR_TOKEN_INVALID);
            case NOT_FOUND -> new BadRequestException(MessageConstants.ERROR_EMAIL_VERIFICATION_NOT_FOUND);
            case INVALID_STATE, ALREADY_VERIFIED ->
                new BadRequestException(MessageConstants.ERROR_EMAIL_VERIFICATION_INVALID_STATE);
            case INVALID_PASSWORD -> new BadRequestException(MessageConstants.ERROR_INVALID_PASSWORD);
            // a lock is already running: "try again after {0}" with its end
            case LOCKED ->
                new TooManyRequestsException(
                        MessageConstants.ERROR_EMAIL_VERIFICATION_TOO_MANY_ATTEMPTS,
                        String.valueOf(e.getLockedUntil()));
            // the limit was reached: "locked for {0} minute(s)"
            case TOO_MANY_ATTEMPTS ->
                new TooManyRequestsException(
                        MessageConstants.ERROR_EMAIL_VERIFICATION_LOCKED,
                        String.valueOf(minutesUntil(e.getLockedUntil(), clock)));
            case SEND_FAILED -> new ExternalServiceException(MessageConstants.ERROR_EMAIL_VERIFICATION_SEND_FAILED);
        };
    }

    /** Whole minutes left, rounded up, at least 1. */
    static long minutesUntil(Instant until, Clock clock) {
        if (until == null) {
            return 1;
        }
        long seconds = Duration.between(clock.instant(), until).getSeconds();
        return Math.max(1, (seconds + 59) / 60);
    }
}
