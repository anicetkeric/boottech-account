/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web.dto;

import jakarta.validation.constraints.NotBlank;

import io.swagger.v3.oas.annotations.media.Schema;

/** Body of {@code verify-email}: the link token only (no email). */
@Schema(name = "VerifyEmailRequest")
public record VerifyEmailRequest(
        @NotBlank @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String token) {

    @Override
    public String toString() {
        return "VerifyEmailRequest[]";
    }
}
