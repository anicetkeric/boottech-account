/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.boottech.account.core.AccountEvent;
import com.boottech.account.starter.event.AccountApplicationEvent;
import com.boottech.account.starter.event.AccountEventTypes;
import com.boottech.account.starter.event.RedisCloudEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Rule 11: the events carry record id, process and organization, no token and no email. */
class RedisCloudEventPublisherTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ApplicationEventPublisher local = mock(ApplicationEventPublisher.class);
    private final RedisCloudEventPublisher publisher =
            new RedisCloudEventPublisher(redis, "account-events", "/boottech-account", local);

    @Test
    void publishesACloudEventOnTheChannelAndASpringEvent() throws Exception {
        UUID id = UUID.randomUUID();
        AccountEvent event = new AccountEvent(id, "INVITE", "org-1");

        publisher.invitationAccepted(event);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq("account-events"), json.capture());
        JsonNode envelope = new ObjectMapper().readTree(json.getValue());
        assertThat(envelope.get("type").asText()).isEqualTo(AccountEventTypes.INVITATION_ACCEPTED);
        assertThat(envelope.get("source").asText()).isEqualTo("/boottech-account");
        assertThat(envelope.get("subject").asText()).isEqualTo("org-1");
        JsonNode data = envelope.get("data");
        assertThat(data.get("recordId").asText()).isEqualTo(id.toString());
        assertThat(data.get("process").asText()).isEqualTo("INVITE");
        assertThat(data.size()).isEqualTo(3);
        verify(local).publishEvent(new AccountApplicationEvent(AccountEventTypes.INVITATION_ACCEPTED, event));
    }

    @Test
    void accountVerifiedHasItsOwnType() throws Exception {
        publisher.accountVerified(new AccountEvent(UUID.randomUUID(), "OWNER", null));

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq("account-events"), json.capture());
        assertThat(new ObjectMapper().readTree(json.getValue()).get("type").asText())
                .isEqualTo(AccountEventTypes.ACCOUNT_VERIFIED);
    }
}
