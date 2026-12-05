/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.Instant;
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

import com.boottech.account.core.AccountStatus;

/** Row of {@code account_verification}. The id is assigned by the core; the clear email is never stored. */
@Getter
@Setter
@Entity(name = "AccountVerification")
@Table(name = AccountVerificationEntity.TABLE)
public class AccountVerificationEntity {

    public static final String TABLE = "account_verification";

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

    @Column(nullable = false, length = 64)
    private String nonceHash;

    private Instant lastSentAt;

    @Column(nullable = false)
    private int resendCount;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, String> context = new HashMap<>();

    @Override
    public String toString() {
        return "AccountVerificationEntity[id=" + id + ", process=" + process + ", status=" + status + "]";
    }
}
