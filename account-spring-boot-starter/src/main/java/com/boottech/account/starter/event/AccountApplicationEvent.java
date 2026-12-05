/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.event;

import com.boottech.account.core.AccountEvent;

/**
 * Spring application event published for {@code AccountVerified} and {@code InvitationAccepted}.
 *
 * @param type one of {@link AccountEventTypes}
 * @param payload record id, process, organization; no email, no token
 */
public record AccountApplicationEvent(String type, AccountEvent payload) {}
