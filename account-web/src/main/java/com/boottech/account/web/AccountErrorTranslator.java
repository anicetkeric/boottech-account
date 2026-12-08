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
import com.boottech.core.exceptions.ServiceException;
import com.boottech.core.exceptions.TooManyRequestsException;

/**
 * Maps a library refusal to the {@code boottech-core} exception the product's {@code BaseControllerAdvice} renders,
 * with the {@code MessageConstants} code of account-verification 13.3 L1 step 8. Used by the three public routes and by
 * a product's own routes on {@code AccountService} (an admin resend: {@code SEND_FAILED}, {@code ALREADY_VERIFIED}).
 * {@code INVALID_PASSWORD} is turned into a field error by the controller. No argument ever holds a token or an email.
 *
 * <p>A product that answers {@code ALREADY_VERIFIED} differently (a 409 for instance) checks the code before calling.
 */
public final class AccountErrorTranslator {

    private AccountErrorTranslator() {}

    /** The {@code boottech-core} exception for the refusal; {@code clock} gives the minutes left of a lock. */
    public static ServiceException translate(AccountException e, Clock clock) {
        return switch (e.getCode()) {
            case TOKEN_INVALID -> new BadRequestException(MessageConstants.ERROR_TOKEN_INVALID);
            case NOT_FOUND -> new BadRequestException(MessageConstants.ERROR_EMAIL_VERIFICATION_NOT_FOUND);
            case INVALID_STATE -> new BadRequestException(MessageConstants.ERROR_EMAIL_VERIFICATION_INVALID_STATE);
            case INVALID_PASSWORD -> new BadRequestException(MessageConstants.ERROR_INVALID_PASSWORD);
            // "locked for {0} minute(s)": minutes left
            case LOCKED ->
                new TooManyRequestsException(
                        MessageConstants.ERROR_EMAIL_VERIFICATION_LOCKED,
                        String.valueOf(minutesUntil(e.getLockedUntil(), clock)));
            // "try again after {0}": the end of the lock
            case TOO_MANY_ATTEMPTS ->
                new TooManyRequestsException(
                        MessageConstants.ERROR_EMAIL_VERIFICATION_TOO_MANY_ATTEMPTS,
                        String.valueOf(e.getLockedUntil()));
            // product routes only (admin resend), never raised by the three public routes
            case SEND_FAILED -> new BadRequestException(MessageConstants.ERROR_EMAIL_VERIFICATION_SEND_FAILED);
            case ALREADY_VERIFIED -> new BadRequestException(MessageConstants.ERROR_EMAIL_VERIFICATION_INVALID_STATE);
        };
    }

    /** Whole minutes left until {@code until}, rounded up, at least 1 (1 when unknown). */
    public static long minutesUntil(Instant until, Clock clock) {
        if (until == null) {
            return 1;
        }
        long seconds = Duration.between(clock.instant(), until).getSeconds();
        return Math.max(1, (seconds + 59) / 60);
    }
}
