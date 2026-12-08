/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.boottech.account.core.model.AccountRecord;

/** Persistence of {@link AccountRecord}. Implemented by {@code account-jpa} or by the product. */
public interface AccountTokenRepositoryPort {

    /**
     * Inserts a new record. A duplicate user or email is a {@code DataIntegrityViolation}-like failure of the adapter.
     */
    AccountRecord insert(AccountRecord record);

    /**
     * Updates an existing record, matched on {@code id} and {@code version}. When no row matches (the row was deleted
     * or changed meanwhile) it must throw an optimistic-locking failure and never insert.
     */
    AccountRecord update(AccountRecord record);

    Optional<AccountRecord> findByUserId(String userId);

    Optional<AccountRecord> findByEmailHash(String emailHash);

    /** {@code PENDING_VERIFICATION} records of the process created before the threshold, oldest first. */
    default List<AccountRecord> findPendingCreatedBefore(String process, Instant threshold, int limit) {
        return findPendingCreatedBefore(process, threshold, null, limit);
    }

    /**
     * Keyset page of {@link #findPendingCreatedBefore(String, Instant, int)}: ordered by {@code (createdAt, id)}, and
     * when {@code after} is not null only the records strictly after it in that order. Lets a caller walk past records
     * it chose to skip.
     */
    List<AccountRecord> findPendingCreatedBefore(String process, Instant threshold, AccountRecord after, int limit);

    void deleteByUserId(String userId);

    /**
     * Deletes the record of the user only if it is still {@code PENDING_VERIFICATION} at that {@code version}.
     *
     * @return true when exactly one row went
     */
    boolean deletePending(String userId, long version);
}
