/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Success body of the three routes: {@code { "message": string }}, translated for the request locale. */
@Schema(name = "AccountMessageResponse")
public record AccountMessageResponse(String message) {}
