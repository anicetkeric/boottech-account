/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import com.boottech.account.core.model.AccountRecord;

/** Product work after the directory user is enabled and the record is {@code ACTIVE}. */
public interface TenantProvisioningPort {

    void afterVerification(AccountRecord record);
}
