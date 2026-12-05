/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web.dto;

import jakarta.validation.constraints.NotBlank;

import io.swagger.v3.oas.annotations.media.Schema;

/** Body of {@code accept-invitation}. The password rule itself is the product's {@code PasswordPolicyPort}. */
@Schema(name = "AcceptInvitationRequest")
public record AcceptInvitationRequest(
        @NotBlank @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String token,

        @NotBlank @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "password")
        String newPassword) {

    @Override
    public String toString() {
        return "AcceptInvitationRequest[]";
    }
}
