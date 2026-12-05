/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.event;

import org.springframework.context.ApplicationEventPublisher;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.boottech.account.core.model.AccountEvent;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.event.CloudEventHelper;

/**
 * Default {@link AccountEventPublisherPort}: builds the CloudEvent with {@link CloudEventHelper} (source
 * {@value #SOURCE}, subject = organization id) and publishes it as an {@link AccountCloudEvent}.
 */
public class CloudEventAccountEventPublisher implements AccountEventPublisherPort {

    public static final String SOURCE = "/boottech-account";

    private final ApplicationEventPublisher publisher;
    private final ObjectMapper mapper = new ObjectMapper();

    public CloudEventAccountEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void accountVerified(AccountEvent event) {
        publish(AccountEventTypes.ACCOUNT_VERIFIED, event);
    }

    @Override
    public void invitationAccepted(AccountEvent event) {
        publish(AccountEventTypes.INVITATION_ACCEPTED, event);
    }

    private void publish(String type, AccountEvent event) {
        publisher.publishEvent(new AccountCloudEvent(
                type, CloudEventHelper.toJson(type, SOURCE, event.organizationId(), event, mapper)));
    }
}
