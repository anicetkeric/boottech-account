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

    AccountRecord save(AccountRecord record);

    Optional<AccountRecord> findByUserId(String userId);

    Optional<AccountRecord> findByEmailHash(String emailHash);

    /** {@code PENDING_VERIFICATION} records of the process created before the threshold, oldest first. */
    List<AccountRecord> findPendingCreatedBefore(String process, Instant threshold, int limit);

    void deleteByUserId(String userId);
}
