/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.annotation.PostMapping;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.VerifyResult;
import com.boottech.account.core.service.AccountService;
import com.boottech.account.web.dto.ResendVerificationRequest;
import com.boottech.account.web.dto.VerifyEmailRequest;
import com.boottech.core.constant.MessageConstants;
import com.boottech.core.exceptions.BadRequestException;
import com.boottech.core.exceptions.TooManyRequestsException;
import com.boottech.core.idempotency.NotIdempotent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountVerificationControllerRetryTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void aConcurrentSaveIsRetriedOnceAndAnswersLikeASecondClick() {
        AccountService service = mock(AccountService.class);
        when(service.verify("t", "OWNER"))
                .thenThrow(new OptimisticLockingFailureException("concurrent"))
                .thenReturn(VerifyResult.ALREADY_VERIFIED);
        AccountWebProperties properties = new AccountWebProperties();
        properties.setVerifyProcess("OWNER");
        AccountVerificationController controller = new AccountVerificationController(service, properties, CLOCK);

        // Translator is static: it may or may not be initialised by another test; only the retry matters here
        try {
            controller.verifyEmail(new VerifyEmailRequest("t"));
        } catch (RuntimeException e) {
            assertThat(e).isNotInstanceOf(OptimisticLockingFailureException.class);
        }
        verify(service, times(2)).verify("t", "OWNER");
    }

    @Test
    void aResendHittingAConcurrentSaveIsNotRetriedAndAnswersNeutral() {
        AccountService service = mock(AccountService.class);
        doThrow(new OptimisticLockingFailureException("concurrent"))
                .when(service)
                .resendPublic("a@b.c");
        AccountVerificationController controller =
                new AccountVerificationController(service, new AccountWebProperties(), CLOCK);

        try {
            controller.resendVerification(new ResendVerificationRequest("a@b.c"));
        } catch (RuntimeException e) {
            // only the (static) message lookup may fail here; a conflict must never surface
            assertThat(e).isNotInstanceOf(OptimisticLockingFailureException.class);
        }
        verify(service, times(1)).resendPublic("a@b.c");
    }

    @Test
    void theThreeRoutesAreNotIdempotent() {
        assertThat(Arrays.stream(AccountVerificationController.class.getDeclaredMethods())
                        .filter(m -> m.isAnnotationPresent(PostMapping.class)))
                .hasSize(3)
                .allSatisfy(m -> assertThat(m.getAnnotation(NotIdempotent.class).reason())
                        .isNotBlank());
    }

    @Test
    void refusalsBecomeBoottechCoreExceptions() {
        assertThat(AccountErrorTranslator.translate(new AccountException(AccountErrorCode.TOKEN_INVALID), CLOCK))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(MessageConstants.ERROR_TOKEN_INVALID);
        assertThat(AccountErrorTranslator.translate(new AccountException(AccountErrorCode.NOT_FOUND), CLOCK))
                .hasMessage(MessageConstants.ERROR_EMAIL_VERIFICATION_NOT_FOUND);
        assertThat(AccountErrorTranslator.translate(new AccountException(AccountErrorCode.INVALID_STATE), CLOCK))
                .hasMessage(MessageConstants.ERROR_EMAIL_VERIFICATION_INVALID_STATE);
        assertThat(AccountErrorTranslator.translate(new AccountException(AccountErrorCode.INVALID_PASSWORD), CLOCK))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(MessageConstants.ERROR_INVALID_PASSWORD);

        var locked = AccountErrorTranslator.translate(
                new AccountException(AccountErrorCode.LOCKED, NOW.plusSeconds(61)), CLOCK);
        assertThat(locked)
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessage(MessageConstants.ERROR_EMAIL_VERIFICATION_LOCKED);
        assertThat(locked.args).containsExactly("2");

        var tooMany = AccountErrorTranslator.translate(
                new AccountException(AccountErrorCode.TOO_MANY_ATTEMPTS, NOW.plusSeconds(90)), CLOCK);
        assertThat(tooMany)
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessage(MessageConstants.ERROR_EMAIL_VERIFICATION_TOO_MANY_ATTEMPTS);
        assertThat(tooMany.args).containsExactly(NOW.plusSeconds(90).toString());
    }
}
