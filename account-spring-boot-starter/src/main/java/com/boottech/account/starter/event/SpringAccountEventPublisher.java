/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.event;

import org.springframework.context.ApplicationEventPublisher;

import com.boottech.account.core.AccountEvent;
import com.boottech.account.core.port.AccountEventPublisherPort;

/** Default publisher when no Redis channel is configured: in-process Spring events. */
public class SpringAccountEventPublisher implements AccountEventPublisherPort {

    private final ApplicationEventPublisher publisher;

    public SpringAccountEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void accountVerified(AccountEvent event) {
        publisher.publishEvent(new AccountApplicationEvent(AccountEventTypes.ACCOUNT_VERIFIED, event));
    }

    @Override
    public void invitationAccepted(AccountEvent event) {
        publisher.publishEvent(new AccountApplicationEvent(AccountEventTypes.INVITATION_ACCEPTED, event));
    }
}
