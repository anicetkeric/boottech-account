/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.core.constant.MessageConstants;
import com.boottech.core.exceptions.BadRequestException;
import com.boottech.core.exceptions.ServiceException;
import com.boottech.core.exceptions.TooManyRequestsException;

import static org.assertj.core.api.Assertions.assertThat;

/** Every library refusal becomes a client error, the admin-route codes included (never a 500). */
class AccountErrorTranslatorTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static ServiceException translate(AccountErrorCode code) {
        return AccountErrorTranslator.translate(new AccountException(code, NOW.plusSeconds(61)), CLOCK);
    }

    @Test
    void theAdminRouteCodesAreBadRequests() {
        assertThat(translate(AccountErrorCode.SEND_FAILED))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(MessageConstants.ERROR_EMAIL_VERIFICATION_SEND_FAILED);
        assertThat(translate(AccountErrorCode.ALREADY_VERIFIED))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(MessageConstants.ERROR_EMAIL_VERIFICATION_INVALID_STATE);
    }

    @Test
    void everyCodeIsAClientError() {
        for (AccountErrorCode code : AccountErrorCode.values()) {
            assertThat(translate(code))
                    .as(code.name())
                    .isInstanceOfAny(BadRequestException.class, TooManyRequestsException.class);
        }
    }

    @Test
    void aLockGivesTheMinutesLeftRoundedUp() {
        assertThat(translate(AccountErrorCode.LOCKED).args).containsExactly("2");
        assertThat(AccountErrorTranslator.minutesUntil(null, CLOCK)).isEqualTo(1);
        assertThat(AccountErrorTranslator.minutesUntil(NOW.minusSeconds(5), CLOCK))
                .isEqualTo(1);
    }
}
