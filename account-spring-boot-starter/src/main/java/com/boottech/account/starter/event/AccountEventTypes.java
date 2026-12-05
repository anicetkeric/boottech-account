/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.event;

/**
 * CloudEvent {@code type} values of the library, reverse-domain like {@code boottech-event-bus}
 * {@code CloudEventTypes}. They name no product: the product reads the {@code process} of the payload.
 */
public final class AccountEventTypes {

    public static final String ACCOUNT_VERIFIED = "com.boottechnologies.account.verified";
    public static final String INVITATION_ACCEPTED = "com.boottechnologies.account.invitation.accepted";

    private AccountEventTypes() {}
}
