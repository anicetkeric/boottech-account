/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import lombok.Getter;
import lombok.Setter;

import com.boottech.account.core.model.AccountStatus;

/**
 * Row of the verification table ({@value #DEFAULT_TABLE} unless {@code boottech.account.jpa.table-name} says
 * otherwise). The id is assigned by the core; the clear email is never stored; timestamps are UTC.
 */
@Getter
@Setter
@Entity(name = "BoottechAccount")
@Table(name = AccountEntity.DEFAULT_TABLE)
public class AccountEntity {

    public static final String DEFAULT_TABLE = "account_verification";

    @Id
    private UUID id;

    @Column(nullable = false, length = 64)
    private String userId;

    @Column(nullable = false, length = 64)
    private String emailHash;

    @Column(nullable = false, length = 64)
    private String process;

    @Column(length = 64)
    private String organizationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AccountStatus status;

    @Column(length = 64)
    private String nonceHash;

    private LocalDateTime lastSentAt;

    @Column(nullable = false)
    private int resendCount;

    @Column(nullable = false)
    private LocalDateTime createdOn;

    private LocalDateTime updatedOn;

    @Version
    private Long version;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> context = new HashMap<>();

    @Override
    public String toString() {
        return "AccountEntity[id=" + id + ", process=" + process + ", status=" + status + "]";
    }
}
