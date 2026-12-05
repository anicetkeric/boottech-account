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

    @Override
    public AccountRecord save(AccountRecord record) {
        saves++;
        byUser.put(record.userId(), record);
        return record;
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
    public List<AccountRecord> findPendingCreatedBefore(String process, Instant threshold, int limit) {
        reads++;
        List<AccountRecord> found = new ArrayList<>(byUser.values().stream()
                .filter(r -> r.process().equals(process))
                .filter(r -> r.status() == AccountStatus.PENDING_VERIFICATION)
                .filter(r -> r.createdAt().isBefore(threshold))
                .sorted(Comparator.comparing(AccountRecord::createdAt))
                .limit(limit)
                .toList());
        return found;
    }

    @Override
    public void deleteByUserId(String userId) {
        byUser.remove(userId);
    }
}
