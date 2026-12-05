/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.model.VerificationMail;
import com.boottech.account.core.model.WelcomeMail;
import com.boottech.account.core.port.AccountTokenRepositoryPort;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;

/** In-memory product-side ports, for the context tests. */
final class ProductPorts {

    private ProductPorts() {}

    static class Repository implements AccountTokenRepositoryPort {
        final Map<String, AccountRecord> byUserId = new ConcurrentHashMap<>();

        @Override
        public AccountRecord save(AccountRecord record) {
            byUserId.put(record.userId(), record);
            return record;
        }

        @Override
        public Optional<AccountRecord> findByUserId(String userId) {
            return Optional.ofNullable(byUserId.get(userId));
        }

        @Override
        public Optional<AccountRecord> findByEmailHash(String emailHash) {
            return byUserId.values().stream()
                    .filter(r -> r.emailHash().equals(emailHash))
                    .findFirst();
        }

        @Override
        public List<AccountRecord> findPendingCreatedBefore(String process, Instant threshold, int limit) {
            return byUserId.values().stream()
                    .filter(r -> r.process().equals(process))
                    .filter(r -> r.status() == AccountStatus.PENDING_VERIFICATION)
                    .filter(r -> r.createdAt().isBefore(threshold))
                    .limit(limit)
                    .toList();
        }

        @Override
        public void deleteByUserId(String userId) {
            byUserId.remove(userId);
        }
    }

    static class Mail implements VerificationMailPort {
        final List<VerificationMail> verifications = new ArrayList<>();
        final List<WelcomeMail> welcomes = new ArrayList<>();

        @Override
        public void sendVerification(VerificationMail mail) {
            verifications.add(mail);
        }

        @Override
        public void sendWelcome(WelcomeMail mail) {
            welcomes.add(mail);
        }
    }

    static class Provisioning implements TenantProvisioningPort {
        final List<AccountRecord> done = new ArrayList<>();

        @Override
        public void afterVerification(AccountRecord record) {
            done.add(record);
        }
    }

    static class Directory implements UserDirectoryPort {
        final List<String> enabled = new ArrayList<>();

        @Override
        public AccountUser getUser(String userId) {
            return new AccountUser(userId, userId + "@example.com", "Ana", "fr", enabled.contains(userId));
        }

        @Override
        public void setPassword(String userId, String newPassword) {
            // not needed
        }

        @Override
        public void enableAndVerifyEmail(String userId) {
            enabled.add(userId);
        }

        @Override
        public void delete(String userId) {
            // not needed
        }
    }
}
