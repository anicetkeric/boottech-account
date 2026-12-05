/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.orm.jpa.hibernate.HibernateExceptionTranslator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.boottech.account.core.AccountRecord;
import com.boottech.account.core.AccountStatus;
import com.boottech.account.core.port.AccountTokenRepositoryPort;

/**
 * {@link AccountTokenRepositoryPort} on PostgreSQL through JPA. Each call runs in a transaction, joining the caller's
 * one when it exists. Persistence errors are translated to Spring {@link DataAccessException} (a duplicate user or
 * email is a {@code DataIntegrityViolationException}). A save carrying a stale {@code version} fails with
 * {@link OptimisticLockingFailureException}: two concurrent verifications of the same record cannot both win. No Spring
 * Data repository is declared, so the product's own repository scanning is left untouched.
 */
public class JpaAccountTokenRepository implements AccountTokenRepositoryPort {

    private final EntityManager entityManager;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;
    private final HibernateExceptionTranslator translator = new HibernateExceptionTranslator();

    /** @param entityManager a shared (transaction-bound) entity manager */
    public JpaAccountTokenRepository(EntityManager entityManager, PlatformTransactionManager transactionManager) {
        this.entityManager = entityManager;
        this.writes = new TransactionTemplate(transactionManager);
        this.reads = new TransactionTemplate(transactionManager);
        this.reads.setReadOnly(true);
    }

    @Override
    public AccountRecord save(AccountRecord record) {
        return translated(() -> writes.execute(status -> {
            AccountVerificationEntity entity = entityManager.find(AccountVerificationEntity.class, record.id());
            if (entity == null) {
                entity = new AccountVerificationEntity();
                entity.setId(record.id());
                apply(record, entity);
                entityManager.persist(entity);
            } else {
                if (entity.getVersion() != record.version()) {
                    throw new OptimisticLockingFailureException(
                            "Account record " + record.id() + " was changed concurrently");
                }
                apply(record, entity);
            }
            entityManager.flush();
            return toRecord(entity);
        }));
    }

    @Override
    public Optional<AccountRecord> findByUserId(String userId) {
        return findOne("userId", userId);
    }

    @Override
    public Optional<AccountRecord> findByEmailHash(String emailHash) {
        return findOne("emailHash", emailHash);
    }

    @Override
    public List<AccountRecord> findPendingCreatedBefore(String process, Instant threshold, int limit) {
        return translated(() -> reads.execute(status -> entityManager
                .createQuery(
                        "select e from AccountVerification e where e.process = :process and e.status = :status"
                                + " and e.createdAt < :threshold order by e.createdAt",
                        AccountVerificationEntity.class)
                .setParameter("process", process)
                .setParameter("status", AccountStatus.PENDING_VERIFICATION)
                .setParameter("threshold", threshold)
                .setMaxResults(limit)
                .getResultStream()
                .map(JpaAccountTokenRepository::toRecord)
                .toList()));
    }

    @Override
    public void deleteByUserId(String userId) {
        translated(() -> writes.execute(status -> entityManager
                .createQuery("delete from AccountVerification e where e.userId = :userId")
                .setParameter("userId", userId)
                .executeUpdate()));
    }

    private Optional<AccountRecord> findOne(String attribute, String value) {
        return translated(() -> reads.execute(status -> entityManager
                .createQuery(
                        "select e from AccountVerification e where e." + attribute + " = :value",
                        AccountVerificationEntity.class)
                .setParameter("value", value)
                .getResultStream()
                .findFirst()
                .map(JpaAccountTokenRepository::toRecord)));
    }

    private <T> T translated(Supplier<T> work) {
        try {
            return work.get();
        } catch (RuntimeException e) {
            DataAccessException translated = translator.translateExceptionIfPossible(e);
            throw translated != null ? translated : e;
        }
    }

    private static void apply(AccountRecord record, AccountVerificationEntity entity) {
        entity.setUserId(record.userId());
        entity.setEmailHash(record.emailHash());
        entity.setProcess(record.process());
        entity.setOrganizationId(record.organizationId());
        entity.setStatus(record.status());
        entity.setNonceHash(record.nonceHash());
        entity.setLastSentAt(record.lastSentAt());
        entity.setResendCount(record.resendCount());
        entity.setCreatedAt(record.createdAt());
        entity.setUpdatedAt(record.updatedAt());
        entity.setContext(new HashMap<>(record.context()));
    }

    static AccountRecord toRecord(AccountVerificationEntity entity) {
        return new AccountRecord(
                entity.getId(),
                entity.getUserId(),
                entity.getEmailHash(),
                entity.getProcess(),
                entity.getOrganizationId(),
                entity.getStatus(),
                entity.getNonceHash(),
                entity.getLastSentAt(),
                entity.getResendCount(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getVersion(),
                entity.getContext());
    }
}
