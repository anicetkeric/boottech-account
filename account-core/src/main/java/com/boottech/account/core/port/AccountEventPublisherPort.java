/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import com.boottech.account.core.AccountEvent;

/** Publishes the events. Payload: record id, process, organization. No email, no token. */
public interface AccountEventPublisherPort {

    void accountVerified(AccountEvent event);

    void invitationAccepted(AccountEvent event);
}
