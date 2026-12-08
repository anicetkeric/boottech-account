/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.time.Clock;
import java.util.function.Supplier;

import jakarta.validation.Valid;

import org.springframework.core.MethodParameter;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.AcceptResult;
import com.boottech.account.core.model.VerifyResult;
import com.boottech.account.core.service.AccountService;
import com.boottech.account.web.dto.AcceptInvitationRequest;
import com.boottech.account.web.dto.ResendVerificationRequest;
import com.boottech.account.web.dto.VerifyEmailRequest;
import com.boottech.core.config.servlet.locale.Translator;
import com.boottech.core.constant.MessageConstants;
import com.boottech.core.exceptions.BadRequestException;
import com.boottech.core.idempotency.NotIdempotent;
import com.boottech.core.model.web.response.SuccessResponse;
import com.boottech.web.annotation.ApiController;

/**
 * The three public routes of account verification, under {@code boottech.account.web.base-path}. A success answers a
 * {@code boottech-core} {@code SuccessResponse}; every refusal is a {@code boottech-core} exception rendered as an
 * {@code ErrorResponse} by the product's {@code BaseControllerAdvice}; the library ships no advice.
 */
@Tag(name = "Account verification", description = "Public email verification and invitation acceptance")
@ApiController(path = "${" + AccountWebProperties.PREFIX + ".base-path}")
public class AccountVerificationController {

    private final AccountService accounts;
    private final AccountWebProperties properties;
    private final Clock clock;

    public AccountVerificationController(AccountService accounts, AccountWebProperties properties, Clock clock) {
        this.accounts = accounts;
        this.properties = properties;
        this.clock = clock;
    }

    @Operation(
            summary = "Verify the email of an account",
            description = "Verifies the link token; the same current link used again answers 200 too.")
    @ApiResponse(responseCode = "200", description = "Verified, or already verified (distinct message)")
    @ApiResponse(responseCode = "400", description = "Token invalid, record not found or invalid state")
    @NotIdempotent(reason = "credential: single-use verification token")
    @PostMapping(AccountWebPaths.VERIFY_EMAIL)
    public SuccessResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        VerifyResult result = call(() -> accounts.verify(request.token(), properties.getVerifyProcess()));
        return result == VerifyResult.ALREADY_VERIFIED
                ? message(MessageConstants.SUCCESS_ACCOUNT_ALREADY_VERIFIED)
                : message(MessageConstants.SUCCESS_USER_EMAIL_VALIDATION);
    }

    @Operation(
            summary = "Resend the verification link",
            description = "Neutral answer: the same 200 for a known and an unknown address, a failed send included.")
    @ApiResponse(responseCode = "200", description = "Neutral answer")
    @ApiResponse(responseCode = "429", description = "Resend limit reached, with the end of the lock")
    @NotIdempotent(reason = "guarded by the per-email resend counter")
    @PostMapping(AccountWebPaths.RESEND_VERIFICATION)
    public SuccessResponse resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        try {
            translating(() -> {
                accounts.resendPublic(request.email());
                return null;
            });
        } catch (OptimisticLockingFailureException concurrent) {
            // never retried (a second run would count twice and send a second email): the concurrent winner already
            // sent a current link, so the answer stays the neutral 200
        }
        return message(MessageConstants.SUCCESS_NEW_USER_SENT_EMAIL);
    }

    @Operation(
            summary = "Accept an invitation",
            description = "Sets the password, verifies the email and enables the account in one call; the same current"
                    + " link used again answers 200 too.")
    @ApiResponse(responseCode = "200", description = "Accepted, or already accepted (distinct message)")
    @ApiResponse(responseCode = "400", description = "Token invalid, or password refused (field error on newPassword)")
    @ApiResponse(responseCode = "429", description = "Too many failed attempts, with the end of the lock")
    @NotIdempotent(reason = "credential: single-use invitation token")
    @PostMapping(AccountWebPaths.ACCEPT_INVITATION)
    public SuccessResponse acceptInvitation(@Valid @RequestBody AcceptInvitationRequest request)
            throws MethodArgumentNotValidException {
        AcceptResult result;
        try {
            result = call(() ->
                    accounts.acceptInvitation(request.token(), request.newPassword(), properties.getAcceptProcess()));
        } catch (BadRequestException e) {
            if (MessageConstants.ERROR_INVALID_PASSWORD.equals(e.getMessage())) {
                throw passwordRefused(request);
            }
            throw e;
        }
        if (result == AcceptResult.ALREADY_DONE) {
            return message(MessageConstants.SUCCESS_ACCOUNT_ALREADY_VERIFIED);
        }
        return SuccessResponse.builder()
                .message(Translator.toLocale(MessageConstants.SUCCESS_ACTIVATION, new Object[] {"Account"}))
                .build();
    }

    /**
     * Runs verify or accept-invitation, translating refusals. A concurrent save of the same record is retried once: the
     * second run sees the record already active and answers like a second click. Never used for resend.
     */
    private <T> T call(Supplier<T> useCase) {
        return translating(() -> {
            try {
                return useCase.get();
            } catch (OptimisticLockingFailureException concurrent) {
                return useCase.get();
            }
        });
    }

    private <T> T translating(Supplier<T> useCase) {
        try {
            return useCase.get();
        } catch (AccountException e) {
            throw AccountErrorTranslator.translate(e, clock);
        }
    }

    /** The password rule refused it: a field error on {@code newPassword}, rendered like a bean-validation error. */
    private static MethodArgumentNotValidException passwordRefused(AcceptInvitationRequest request) {
        BeanPropertyBindingResult result = new BeanPropertyBindingResult(request, "acceptInvitationRequest");
        String code = MessageConstants.ERROR_INVALID_PASSWORD;
        result.addError(new FieldError(
                "acceptInvitationRequest",
                "newPassword",
                null,
                false,
                new String[] {code},
                null,
                Translator.toLocale(code)));
        return new MethodArgumentNotValidException(ACCEPT_BODY, result);
    }

    private static final MethodParameter ACCEPT_BODY = acceptBody();

    private static MethodParameter acceptBody() {
        try {
            return new MethodParameter(
                    AccountVerificationController.class.getMethod("acceptInvitation", AcceptInvitationRequest.class),
                    0);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Success body shared by every Boottech API: {@code { "data": null, "message": string }}, translated. */
    private static SuccessResponse message(String key) {
        return SuccessResponse.builder().message(Translator.toLocale(key)).build();
    }
}
