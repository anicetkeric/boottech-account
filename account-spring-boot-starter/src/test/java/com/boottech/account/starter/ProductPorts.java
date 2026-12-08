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
        public AccountRecord insert(AccountRecord record) {
            byUserId.put(record.userId(), record);
            return record;
        }

        @Override
        public AccountRecord update(AccountRecord record) {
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
        public List<AccountRecord> findPendingCreatedBefore(
                String process, Instant threshold, AccountRecord after, int limit) {
            return byUserId.values().stream()
                    .filter(r -> r.process().equals(process))
                    .filter(r -> r.status() == AccountStatus.PENDING_VERIFICATION)
                    .filter(r -> r.createdAt().isBefore(threshold))
                    .sorted(java.util.Comparator.comparing(AccountRecord::createdAt)
                            .thenComparing(AccountRecord::id))
                    .filter(r -> after == null
                            || java.util.Comparator.comparing(AccountRecord::createdAt)
                                            .thenComparing(AccountRecord::id)
                                            .compare(r, after)
                                    > 0)
                    .limit(limit)
                    .toList();
        }

        @Override
        public void deleteByUserId(String userId) {
            byUserId.remove(userId);
        }

        @Override
        public boolean deletePending(String userId, long version) {
            AccountRecord current = byUserId.get(userId);
            if (current == null
                    || current.status() != AccountStatus.PENDING_VERIFICATION
                    || current.version() != version) {
                return false;
            }
            byUserId.remove(userId);
            return true;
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
