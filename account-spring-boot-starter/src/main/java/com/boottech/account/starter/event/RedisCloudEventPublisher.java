/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter.event;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.boottech.account.core.AccountEvent;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.event.CloudEventHelper;

/**
 * Publishes the events as CloudEvents v1.0 ({@code boottech-event-bus}) on a Redis channel, the transport of the
 * Boottech products, and also as Spring application events for in-process listeners. Subject = organization id.
 */
public class RedisCloudEventPublisher implements AccountEventPublisherPort {

    private final StringRedisTemplate redis;
    private final String channel;
    private final String source;
    private final SpringAccountEventPublisher local;
    private final ObjectMapper mapper = new ObjectMapper();

    public RedisCloudEventPublisher(
            StringRedisTemplate redis, String channel, String source, ApplicationEventPublisher publisher) {
        this.redis = redis;
        this.channel = channel;
        this.source = source;
        this.local = new SpringAccountEventPublisher(publisher);
    }

    @Override
    public void accountVerified(AccountEvent event) {
        local.accountVerified(event);
        send(AccountEventTypes.ACCOUNT_VERIFIED, event);
    }

    @Override
    public void invitationAccepted(AccountEvent event) {
        local.invitationAccepted(event);
        send(AccountEventTypes.INVITATION_ACCEPTED, event);
    }

    private void send(String type, AccountEvent event) {
        redis.convertAndSend(channel, CloudEventHelper.toJson(type, source, event.organizationId(), event, mapper));
    }
}
