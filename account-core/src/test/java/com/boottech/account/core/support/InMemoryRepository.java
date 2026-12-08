/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.support;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.port.AccountTokenRepositoryPort;

public class InMemoryRepository implements AccountTokenRepositoryPort {

    public final Map<String, AccountRecord> byUser = new LinkedHashMap<>();
    public int reads;
    public int saves;

    private static final Comparator<AccountRecord> ORDER =
            Comparator.comparing(AccountRecord::createdAt).thenComparing(AccountRecord::id);

    @Override
    public AccountRecord insert(AccountRecord record) {
        saves++;
        byUser.put(record.userId(), record);
        return record;
    }

    @Override
    public AccountRecord update(AccountRecord record) {
        saves++;
        AccountRecord current = byUser.get(record.userId());
        if (current == null || current.version() != record.version()) {
            throw new IllegalStateException("record gone or changed");
        }
        AccountRecord next = new AccountRecord(
                record.id(),
                record.userId(),
                record.emailHash(),
                record.process(),
                record.organizationId(),
                record.status(),
                record.nonceHash(),
                record.lastSentAt(),
                record.resendCount(),
                record.createdAt(),
                record.updatedAt(),
                record.version() + 1,
                record.context());
        byUser.put(record.userId(), next);
        return next;
    }

    @Override
    public Optional<AccountRecord> findByUserId(String userId) {
        reads++;
        return Optional.ofNullable(byUser.get(userId));
    }

    @Override
    public Optional<AccountRecord> findByEmailHash(String emailHash) {
        reads++;
        return byUser.values().stream()
                .filter(r -> r.emailHash().equals(emailHash))
                .findFirst();
    }

    @Override
    public List<AccountRecord> findPendingCreatedBefore(
            String process, Instant threshold, AccountRecord after, int limit) {
        reads++;
        List<AccountRecord> found = new ArrayList<>(byUser.values().stream()
                .filter(r -> r.process().equals(process))
                .filter(r -> r.status() == AccountStatus.PENDING_VERIFICATION)
                .filter(r -> r.createdAt().isBefore(threshold))
                .sorted(ORDER)
                .filter(r -> after == null || ORDER.compare(r, after) > 0)
                .limit(limit)
                .toList());
        return found;
    }

    @Override
    public void deleteByUserId(String userId) {
        byUser.remove(userId);
    }

    @Override
    public boolean deletePending(String userId, long version) {
        AccountRecord current = byUser.get(userId);
        if (current == null || current.status() != AccountStatus.PENDING_VERIFICATION || current.version() != version) {
            return false;
        }
        byUser.remove(userId);
        return true;
    }
}
