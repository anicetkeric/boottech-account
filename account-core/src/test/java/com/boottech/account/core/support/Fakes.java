/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.support;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.boottech.account.core.model.AccountEvent;
import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.model.VerificationMail;
import com.boottech.account.core.model.WelcomeMail;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;

/** Hand-written fakes of the product-side ports. */
public final class Fakes {

    private Fakes() {}

    public static class Mail implements VerificationMailPort {
        public final List<VerificationMail> verifications = new ArrayList<>();
        public final List<WelcomeMail> welcomes = new ArrayList<>();
        public boolean failVerification;
        public boolean failWelcome;

        @Override
        public void sendVerification(VerificationMail mail) {
            if (failVerification) {
                throw new IllegalStateException("smtp down for " + mail.email());
            }
            verifications.add(mail);
        }

        @Override
        public void sendWelcome(WelcomeMail mail) {
            if (failWelcome) {
                throw new IllegalStateException("smtp down for " + mail.email());
            }
            welcomes.add(mail);
        }

        public String lastToken() {
            return verifications.get(verifications.size() - 1).token();
        }
    }

    public static class Directory implements UserDirectoryPort {
        public final Map<String, AccountUser> users = new HashMap<>();
        public final List<String> enabled = new ArrayList<>();
        public final List<String> deleted = new ArrayList<>();
        public final Map<String, String> passwords = new HashMap<>();
        public boolean failEnable;
        public boolean failSetPassword;
        public boolean failDelete;
        public boolean failGetUser;
        /** Runs inside {@code getUser}, to simulate a concurrent change. */
        public Runnable onGetUser;

        public void add(String id, String email) {
            users.put(id, new AccountUser(id, email, "Ana", "fr", false));
        }

        @Override
        public AccountUser getUser(String userId) {
            if (onGetUser != null) {
                onGetUser.run();
            }
            if (failGetUser) {
                throw new IllegalStateException("keycloak down");
            }
            return users.get(userId);
        }

        @Override
        public void setPassword(String userId, String newPassword) {
            if (failSetPassword) {
                throw new IllegalStateException("keycloak down");
            }
            passwords.put(userId, newPassword);
        }

        @Override
        public void enableAndVerifyEmail(String userId) {
            if (failEnable) {
                throw new IllegalStateException("keycloak down");
            }
            enabled.add(userId);
        }

        @Override
        public void delete(String userId) {
            // Port contract: a user already gone counts as success (no exception), like the Keycloak adapter.
            if (failDelete) {
                throw new IllegalStateException("keycloak down");
            }
            deleted.add(userId);
        }
    }

    public static class Provisioning implements TenantProvisioningPort {
        public final List<AccountRecord> calls = new ArrayList<>();
        public boolean fail;

        @Override
        public void afterVerification(AccountRecord record) {
            calls.add(record);
            if (fail) {
                throw new IllegalStateException("provisioning failed");
            }
        }
    }

    public static class Events implements AccountEventPublisherPort {
        public final List<AccountEvent> verified = new ArrayList<>();
        public final List<AccountEvent> accepted = new ArrayList<>();

        @Override
        public void accountVerified(AccountEvent event) {
            verified.add(event);
        }

        @Override
        public void invitationAccepted(AccountEvent event) {
            accepted.add(event);
        }
    }
}
