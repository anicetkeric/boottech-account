/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.event;

/**
 * Spring application event carrying one library event as a CloudEvents v1.0 JSON envelope ({@code boottech-event-bus}).
 * The product forwards it to its own transport. The data holds record id, process and organization: no email, no token.
 *
 * @param type one of {@link AccountEventTypes}
 * @param json the {@code application/cloudevents+json} envelope
 */
public record AccountCloudEvent(String type, String json) {}
