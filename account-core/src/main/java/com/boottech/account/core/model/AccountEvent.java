/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.model;

import java.util.UUID;

/** Event payload: record id, process and organization. No email, no token. */
public record AccountEvent(UUID recordId, String process, String organizationId) {}
