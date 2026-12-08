/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Getter;
import lombok.Setter;

/** {@code boottech.account.jpa.*}. */
@Getter
@Setter
@ConfigurationProperties(prefix = "boottech.account.jpa")
public class AccountJpaProperties {

    /** Name of the verification table in the product's schema. */
    private String tableName = AccountEntity.DEFAULT_TABLE;
}
