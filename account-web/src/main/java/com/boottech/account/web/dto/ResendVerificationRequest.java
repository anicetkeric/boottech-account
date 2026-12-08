/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import io.swagger.v3.oas.annotations.media.Schema;

/** Body of {@code resend-verification}. {@code captchaToken} is optional and ignored by the library. */
@Schema(name = "ResendVerificationRequest")
public record ResendVerificationRequest(
        @NotBlank @Email @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String email) {

    @Override
    public String toString() {
        return "ResendVerificationRequest[]";
    }
}
