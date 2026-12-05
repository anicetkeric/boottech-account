/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core;

/** Product SPI of the cleanup: removes what the product created for a never-verified account. */
@FunctionalInterface
public interface PendingAccountDeleter {

    void delete(AccountRecord record);
}
