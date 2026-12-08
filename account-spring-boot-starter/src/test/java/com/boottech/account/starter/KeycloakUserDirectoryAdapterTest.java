/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.model.AccountUser;
import com.boottech.account.starter.iam.KeycloakUserDirectoryAdapter;
import com.boottech.core.exceptions.ResourceNotFoundException;
import com.boottech.iam.model.UserIAM;
import com.boottech.iam.port.UserIAMPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KeycloakUserDirectoryAdapterTest {

    private final UserIAMPort users = mock(UserIAMPort.class);
    private final KeycloakUserDirectoryAdapter adapter = new KeycloakUserDirectoryAdapter(users);

    @Test
    void mapsTheKeycloakUserWithItsLocale() {
        when(users.getById("u1"))
                .thenReturn(UserIAM.builder()
                        .id("u1")
                        .email("ana@example.com")
                        .firstName("Ana")
                        .enabled(true)
                        .attributes(Map.of("locale", List.of("fr")))
                        .build());

        assertThat(adapter.getUser("u1")).isEqualTo(new AccountUser("u1", "ana@example.com", "Ana", "fr", true));
    }

    @Test
    void toleratesAUserWithoutAttributesOrEnabledFlag() {
        when(users.getById("u2"))
                .thenReturn(UserIAM.builder().id("u2").email("b@example.com").build());

        AccountUser user = adapter.getUser("u2");

        assertThat(user.locale()).isNull();
        assertThat(user.enabled()).isFalse();
    }

    @Test
    void aMissingUserIsEmptyAndAnyOtherFailurePropagates() {
        when(users.getById("gone")).thenThrow(new ResourceNotFoundException("error.not-found", "User"));
        when(users.getById("down")).thenThrow(new IllegalStateException("keycloak down"));

        assertThat(adapter.findUser("gone")).isEmpty();
        assertThatThrownBy(() -> adapter.findUser("down")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void delegatesTheWrites() {
        adapter.setPassword("u1", "Sup3r-secret-pw");
        adapter.enableAndVerifyEmail("u1");
        adapter.delete("u1");

        verify(users).resetPassword("u1", "Sup3r-secret-pw", false);
        verify(users).enableUserAndVerifyEmail("u1");
        verify(users).deleteUser("u1");
    }

    @Test
    void deletingAUserAlreadyGoneIsASuccess() {
        doThrow(new IllegalStateException("404")).when(users).deleteUser("gone");
        when(users.getById("gone")).thenThrow(new ResourceNotFoundException("error.not-found", "User"));

        adapter.delete("gone");

        verify(users).deleteUser("gone");
    }

    @Test
    void aDeleteFailureOnAPresentUserPropagates() {
        doThrow(new IllegalStateException("keycloak down")).when(users).deleteUser("u1");
        when(users.getById("u1")).thenReturn(UserIAM.builder().id("u1").build());

        assertThatThrownBy(() -> adapter.delete("u1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("keycloak down");
    }

    @Test
    void aDeleteFailureWhenTheRecheckFailsToo() {
        doThrow(new IllegalStateException("keycloak down")).when(users).deleteUser("u1");
        when(users.getById("u1")).thenThrow(new IllegalStateException("still down"));

        assertThatThrownBy(() -> adapter.delete("u1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("keycloak down")
                .satisfies(e -> assertThat(e.getSuppressed())
                        .singleElement()
                        .satisfies(x -> assertThat(x)
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessage("still down")));
    }
}
