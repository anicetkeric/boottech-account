/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.jpa;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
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

import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.port.AccountTokenRepositoryPort;

/**
 * {@link AccountTokenRepositoryPort} on PostgreSQL through JPA. Each call runs in a transaction, joining the caller's
 * one when it exists. Persistence errors are translated to Spring {@link DataAccessException} (a duplicate user or
 * email is a {@code DataIntegrityViolationException}). An update carrying a stale {@code version}, or whose row is
 * gone, fails with {@link OptimisticLockingFailureException}: two concurrent verifications of the same record cannot
 * both win. No Spring Data repository is declared, so the product's own repository scanning is left untouched.
 */
public class JpaAccountTokenRepositoryAdapter implements AccountTokenRepositoryPort {

    private final EntityManager entityManager;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;
    private final HibernateExceptionTranslator translator = new HibernateExceptionTranslator();

    /** @param entityManager a shared (transaction-bound) entity manager */
    public JpaAccountTokenRepositoryAdapter(
            EntityManager entityManager, PlatformTransactionManager transactionManager) {
        this.entityManager = entityManager;
        this.writes = new TransactionTemplate(transactionManager);
        this.reads = new TransactionTemplate(transactionManager);
        this.reads.setReadOnly(true);
    }

    @Override
    public AccountRecord insert(AccountRecord record) {
        return translated(() -> writes.execute(status -> {
            AccountEntity entity = new AccountEntity();
            entity.setId(record.id());
            apply(record, entity);
            entityManager.persist(entity);
            entityManager.flush();
            return toRecord(entity);
        }));
    }

    @Override
    public AccountRecord update(AccountRecord record) {
        return translated(() -> writes.execute(status -> {
            AccountEntity entity = entityManager.find(AccountEntity.class, record.id());
            if (entity == null || entity.getVersion() == null || entity.getVersion() != record.version()) {
                throw new OptimisticLockingFailureException(
                        "Account record " + record.id() + " was changed or deleted concurrently");
            }
            apply(record, entity);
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
    public List<AccountRecord> findPendingCreatedBefore(
            String process, Instant threshold, AccountRecord after, int limit) {
        return translated(() -> reads.execute(status -> {
            var query = entityManager
                    .createQuery(
                            "select e from BoottechAccount e where e.process = :process and e.status = :status"
                                    + " and e.createdOn < :threshold"
                                    + (after == null
                                            ? ""
                                            : " and (e.createdOn > :afterOn"
                                                    + " or (e.createdOn = :afterOn and e.id > :afterId))")
                                    + " order by e.createdOn, e.id",
                            AccountEntity.class)
                    .setParameter("process", process)
                    .setParameter("status", AccountStatus.PENDING_VERIFICATION)
                    .setParameter("threshold", utc(threshold))
                    .setMaxResults(limit);
            if (after != null) {
                query.setParameter("afterOn", utc(after.createdAt())).setParameter("afterId", after.id());
            }
            return query.getResultStream()
                    .map(JpaAccountTokenRepositoryAdapter::toRecord)
                    .toList();
        }));
    }

    @Override
    public void deleteByUserId(String userId) {
        translated(() -> writes.execute(status -> entityManager
                .createQuery("delete from BoottechAccount e where e.userId = :userId")
                .setParameter("userId", userId)
                .executeUpdate()));
    }

    @Override
    public boolean deletePending(String userId, long version) {
        Integer count = translated(() -> writes.execute(status -> entityManager
                .createQuery("delete from BoottechAccount e where e.userId = :userId and e.status = :status"
                        + " and e.version = :version")
                .setParameter("userId", userId)
                .setParameter("status", AccountStatus.PENDING_VERIFICATION)
                .setParameter("version", version)
                .executeUpdate()));
        return count != null && count == 1;
    }

    private Optional<AccountRecord> findOne(String attribute, String value) {
        return translated(() -> reads.execute(status -> entityManager
                .createQuery("select e from BoottechAccount e where e." + attribute + " = :value", AccountEntity.class)
                .setParameter("value", value)
                .getResultStream()
                .findFirst()
                .map(JpaAccountTokenRepositoryAdapter::toRecord)));
    }

    private <T> T translated(Supplier<T> work) {
        try {
            return work.get();
        } catch (RuntimeException e) {
            DataAccessException translated = translator.translateExceptionIfPossible(e);
            throw translated != null ? translated : e;
        }
    }

    private static void apply(AccountRecord record, AccountEntity entity) {
        entity.setUserId(record.userId());
        entity.setEmailHash(record.emailHash());
        entity.setProcess(record.process());
        entity.setOrganizationId(record.organizationId());
        entity.setStatus(record.status());
        entity.setNonceHash(record.nonceHash());
        entity.setLastSentAt(utc(record.lastSentAt()));
        entity.setResendCount(record.resendCount());
        entity.setCreatedOn(utc(record.createdAt()));
        entity.setUpdatedOn(utc(record.updatedAt()));
        entity.setContext(new HashMap<>(record.context()));
    }

    static AccountRecord toRecord(AccountEntity entity) {
        return new AccountRecord(
                entity.getId(),
                entity.getUserId(),
                entity.getEmailHash(),
                entity.getProcess(),
                entity.getOrganizationId(),
                entity.getStatus(),
                entity.getNonceHash(),
                instant(entity.getLastSentAt()),
                entity.getResendCount(),
                instant(entity.getCreatedOn()),
                instant(entity.getUpdatedOn()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getContext());
    }

    private static LocalDateTime utc(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC);
    }
}
