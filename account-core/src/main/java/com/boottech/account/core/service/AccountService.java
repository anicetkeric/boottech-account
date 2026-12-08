/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;

import com.boottech.account.core.crypto.Hashing;
import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.AcceptResult;
import com.boottech.account.core.model.AccountEvent;
import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.model.CreateAccount;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.model.VerificationMail;
import com.boottech.account.core.model.VerifyResult;
import com.boottech.account.core.model.WelcomeMail;
import com.boottech.account.core.port.AccountEventPublisherPort;
import com.boottech.account.core.port.AccountTokenRepositoryPort;
import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.port.NonceGenerator;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.core.port.PendingAccountDeleter;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;
import com.boottech.account.core.settings.AccountSettings;
import com.boottech.account.core.token.TokenClaims;
import com.boottech.account.core.token.VerificationTokenService;

/**
 * The rules of account verification: pending record, single current link, verification, invitation acceptance, neutral
 * resend, cleanup. No Spring, no HTTP status, no product concept.
 *
 * <p>Log lines carry a record id or a hash, never a token, a password or a clear email.
 */
@Slf4j
public class AccountService {

    /** A cleanup run stops after this many consecutive records failing on a directory lookup or a database read. */
    static final int MAX_CONSECUTIVE_FAILURES = 3;

    /** A cleanup run examines at most this many times {@code batchSize} records. */
    static final int MAX_EXAMINED_PER_BATCH = 10;

    private static final String RESEND_KEY_PREFIX = "resend:";
    private static final String ATTEMPT_KEY_PREFIX = "attempt:";

    private final AccountTokenRepositoryPort repository;
    private final VerificationMailPort mailPort;
    private final TenantProvisioningPort provisioningPort;
    private final UserDirectoryPort directory;
    private final AttemptCounterPort counters;
    private final PasswordPolicyPort passwordPolicy;
    private final AccountEventPublisherPort events;
    private final VerificationTokenService tokens;
    private final AccountSettings settings;
    private final Clock clock;
    private final NonceGenerator nonces;

    @SuppressWarnings("java:S107")
    public AccountService(
            AccountTokenRepositoryPort repository,
            VerificationMailPort mailPort,
            TenantProvisioningPort provisioningPort,
            UserDirectoryPort directory,
            AttemptCounterPort counters,
            PasswordPolicyPort passwordPolicy,
            AccountEventPublisherPort events,
            VerificationTokenService tokens,
            AccountSettings settings,
            Clock clock,
            NonceGenerator nonces) {
        this.repository = repository;
        this.mailPort = mailPort;
        this.provisioningPort = provisioningPort;
        this.directory = directory;
        this.counters = counters;
        this.passwordPolicy = passwordPolicy;
        this.events = events;
        this.tokens = tokens;
        this.settings = settings;
        this.clock = clock;
        this.nonces = nonces;
    }

    /**
     * Saves the {@code PENDING_VERIFICATION} record with its first nonce hash in one write.
     *
     * @throws IllegalArgumentException if the process is not configured
     * @throws AccountException {@code INVALID_STATE} if a record already exists for the user or the email
     */
    public IssuedLink createPending(CreateAccount request) {
        settings.process(request.process());
        String emailHash = Hashing.emailHash(request.email());
        if (repository.findByUserId(request.userId()).isPresent()
                || repository.findByEmailHash(emailHash).isPresent()) {
            throw new AccountException(AccountErrorCode.INVALID_STATE);
        }
        String nonce = nonces.next();
        String token = tokens.issue(request.userId(), request.process(), nonce);
        Instant now = clock.instant();
        AccountRecord saved = repository.insert(new AccountRecord(
                UUID.randomUUID(),
                request.userId(),
                emailHash,
                request.process(),
                request.organizationId(),
                AccountStatus.PENDING_VERIFICATION,
                Hashing.sha256Hex(nonce),
                now,
                0,
                now,
                now,
                0L,
                request.context()));
        return new IssuedLink(saved.id(), token);
    }

    /** Sends the link. A failure is {@code SEND_FAILED} and never undoes the record: the product decides. */
    public void deliver(IssuedLink link) {
        TokenClaims claims = tokens.parse(link.token());
        try {
            AccountUser user = directory.getUser(claims.userId());
            mailPort.sendVerification(new VerificationMail(
                    link.recordId(),
                    claims.userId(),
                    claims.process(),
                    user.email(),
                    user.firstName(),
                    user.locale(),
                    link.token()));
        } catch (RuntimeException e) {
            LOGGER.warn("Verification email not sent, recordId={}, error={}", link.recordId(), kind(e));
            throw new AccountException(AccountErrorCode.SEND_FAILED);
        }
    }

    /** Verifies an owner account. Order of checks: token, process, record, state, nonce, directory, record, emails. */
    public VerifyResult verify(String token, String expectedProcess) {
        Resolved resolved = resolve(token, expectedProcess);
        if (resolved.alreadyActive()) {
            return VerifyResult.ALREADY_VERIFIED;
        }
        AccountRecord record = resolved.record();
        directory.enableAndVerifyEmail(record.userId());
        AccountRecord active = repository.update(record.withActive(clock.instant()));
        sendWelcome(active);
        try {
            provisioningPort.afterVerification(active);
        } catch (RuntimeException e) {
            LOGGER.warn("Provisioning after verification failed, recordId={}, error={}", active.id(), kind(e));
        }
        publish(() -> events.accountVerified(eventOf(active)), active);
        return VerifyResult.VERIFIED;
    }

    /**
     * One-step invitation: sets the password, enables and verifies the user. Every refusal on the token is the same
     * {@code TOKEN_INVALID}; it counts as a failed attempt only for the subject of a validly signed token (a forged
     * token counts against nobody).
     */
    public AcceptResult acceptInvitation(String token, String newPassword, String expectedProcess) {
        String counterKey = tokens.verifiedSubject(token)
                .map(sub -> ATTEMPT_KEY_PREFIX + Hashing.sha256Hex(sub))
                .orElse(null);
        if (counterKey != null) {
            counters.failedAttemptLock(counterKey).ifPresent(until -> {
                throw new AccountException(AccountErrorCode.TOO_MANY_ATTEMPTS, until);
            });
        }
        Resolved resolved;
        try {
            resolved = resolve(token, expectedProcess);
        } catch (AccountException e) {
            if (counterKey != null) {
                counters.registerFailedAttempt(counterKey, settings.attempts());
            }
            throw new AccountException(AccountErrorCode.TOKEN_INVALID);
        }
        if (resolved.alreadyActive()) {
            return AcceptResult.ALREADY_DONE;
        }
        passwordPolicy.check(newPassword);
        AccountRecord record = resolved.record();
        directory.setPassword(record.userId(), newPassword);
        directory.enableAndVerifyEmail(record.userId());
        AccountRecord active = repository.update(record.withActive(clock.instant()));
        if (counterKey != null) {
            counters.resetFailedAttempts(counterKey);
        }
        sendWelcome(active);
        publish(() -> events.invitationAccepted(eventOf(active)), active);
        return AcceptResult.ACCEPTED;
    }

    /**
     * Neutral resend by email: the counter is read before any lookup; a known and an unknown address answer the same
     * (the limit included). A send failure is logged and returns normally.
     */
    public void resendPublic(String email) {
        String emailHash = Hashing.emailHash(email);
        enforceResendLimit(emailHash);
        repository
                .findByEmailHash(emailHash)
                .filter(r -> r.status() == AccountStatus.PENDING_VERIFICATION)
                .ifPresent(record -> {
                    try {
                        sendNewLink(record);
                    } catch (AccountException e) {
                        LOGGER.warn("Resend not sent, recordId={}", record.id());
                    }
                });
    }

    /** Admin resend: same counter, but the answer is not neutral and a failed send throws {@code SEND_FAILED}. */
    public void resendForUser(String userId) {
        AccountRecord record =
                repository.findByUserId(userId).orElseThrow(() -> new AccountException(AccountErrorCode.NOT_FOUND));
        if (record.status() == AccountStatus.ACTIVE) {
            throw new AccountException(AccountErrorCode.ALREADY_VERIFIED);
        }
        enforceResendLimit(record.emailHash());
        sendNewLink(record);
    }

    /** Removes the record of a deleted user. No error if absent. */
    public void deleteByUserId(String userId) {
        repository.deleteByUserId(userId);
    }

    /**
     * Deletes the pending records of the process older than its {@code unverified-ttl}, oldest first. Never touches an
     * {@code ACTIVE} record; one failing record is logged and skipped. {@code batchSize} is the page size and the
     * maximum number of deletions of one run: skipped records are walked past (keyset paging), so they cannot starve
     * the eligible records behind them. A directory user that no longer exists does not block the deletion; the deleter
     * must tolerate it. A run is also bounded whatever the directory's state: it stops after
     * {@value #MAX_CONSECUTIVE_FAILURES} consecutive records whose directory lookup or database read fails (the
     * directory or the database is then presumably down; a record whose deleter throws is restored and does not count,
     * so a few permanently failing records cannot block the eligible ones behind them) and after examining
     * {@value #MAX_EXAMINED_PER_BATCH} times {@code batchSize} records; the next run starts again from the oldest.
     *
     * @param deleter product SPI; when null, the directory user is deleted
     * @return the number of records deleted
     */
    public int cleanupPending(String process, PendingAccountDeleter deleter, int batchSize) {
        var ttl = settings.process(process).unverifiedTtl();
        if (ttl == null) {
            throw new IllegalArgumentException("unverified-ttl is not configured for the process");
        }
        PendingAccountDeleter effective = deleter != null ? deleter : r -> directory.delete(r.userId());
        var threshold = clock.instant().minus(ttl);
        int deleted = 0;
        int enabledButPending = 0;
        int consecutiveFailures = 0;
        long examined = 0;
        long maxExamined = (long) MAX_EXAMINED_PER_BATCH * batchSize;
        boolean stopped = false;
        AccountRecord cursor = null;
        while (deleted < batchSize && !stopped) {
            List<AccountRecord> page = repository.findPendingCreatedBefore(process, threshold, cursor, batchSize);
            for (AccountRecord candidate : page) {
                cursor = candidate;
                examined++;
                try {
                    switch (cleanupOne(candidate, effective)) {
                        case DELETED -> deleted++;
                        case ENABLED_BUT_PENDING -> enabledButPending++;
                        case SKIPPED, DELETER_FAILED -> {}
                    }
                    consecutiveFailures = 0;
                } catch (RuntimeException e) {
                    consecutiveFailures++;
                    LOGGER.warn("Cleanup skipped a record, recordId={}, error={}", candidate.id(), kind(e));
                }
                if (deleted < batchSize
                        && (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES || examined >= maxExamined)) {
                    stopped = true;
                    LOGGER.warn(
                            "Cleanup run stopped early, process={}, examined={}, deleted={}, consecutiveFailures={}",
                            process,
                            examined,
                            deleted,
                            consecutiveFailures);
                    break;
                }
                if (deleted >= batchSize) {
                    break;
                }
            }
            if (page.size() < batchSize) {
                break;
            }
        }
        if (enabledButPending > 0) {
            LOGGER.error(
                    "Cleanup found pending records whose directory user is already enabled, count={}, process={}:"
                            + " a verification enabled the user but did not save the record; needs a human",
                    enabledButPending,
                    process);
        }
        return deleted;
    }

    /**
     * The candidate is a snapshot: re-read it, skip it unless still pending at the same version, skip it when the
     * directory user is already enabled (a verification that enabled it but failed to save the record), then delete the
     * row conditionally and call the deleter only if that row went. A deleter failure puts the row back.
     */
    private CleanupOutcome cleanupOne(AccountRecord candidate, PendingAccountDeleter deleter) {
        AccountRecord record = repository.findByUserId(candidate.userId()).orElse(null);
        if (record == null
                || record.status() != AccountStatus.PENDING_VERIFICATION
                || record.version() != candidate.version()) {
            return CleanupOutcome.SKIPPED;
        }
        // Empty = the user is gone: proceed, the deleter tolerates it. A lookup failure throws and skips the record.
        AccountUser user = directory.findUser(record.userId()).orElse(null);
        if (user != null && user.enabled()) {
            return CleanupOutcome.ENABLED_BUT_PENDING;
        }
        if (!repository.deletePending(record.userId(), record.version())) {
            return CleanupOutcome.SKIPPED;
        }
        try {
            deleter.delete(record);
        } catch (RuntimeException e) {
            restore(record);
            LOGGER.warn("Cleanup skipped a record, recordId={}, error={}", record.id(), kind(e));
            return CleanupOutcome.DELETER_FAILED;
        }
        return CleanupOutcome.DELETED;
    }

    private enum CleanupOutcome {
        DELETED,
        SKIPPED,
        ENABLED_BUT_PENDING,
        /** The deleter threw and the row was put back: a per-record failure, not a sign that the directory is down. */
        DELETER_FAILED
    }

    private void restore(AccountRecord record) {
        try {
            repository.insert(record);
        } catch (RuntimeException e) {
            LOGGER.error(
                    "Cleanup could not restore a record after a failed delete, recordId={}, error={}",
                    record.id(),
                    kind(e));
        }
    }

    // ---------------------------------------------------------------------------------------------

    private record Resolved(AccountRecord record, boolean alreadyActive) {}

    /** Steps 1-5 of the verification order, shared by verify and acceptInvitation. */
    private Resolved resolve(String token, String expectedProcess) {
        TokenClaims claims = tokens.parse(token);
        if (!claims.process().equals(expectedProcess)) {
            throw new AccountException(AccountErrorCode.TOKEN_INVALID);
        }
        AccountRecord record = repository
                .findByUserId(claims.userId())
                .orElseThrow(() -> new AccountException(AccountErrorCode.NOT_FOUND));
        boolean nonceMatches = Hashing.matches(record.nonceHash(), Hashing.sha256Hex(claims.nonce()));
        if (record.status() == AccountStatus.ACTIVE) {
            if (!nonceMatches) {
                throw new AccountException(AccountErrorCode.TOKEN_INVALID);
            }
            return new Resolved(record, true);
        }
        if (record.status() != AccountStatus.PENDING_VERIFICATION) {
            throw new AccountException(AccountErrorCode.INVALID_STATE);
        }
        if (!nonceMatches) {
            throw new AccountException(AccountErrorCode.TOKEN_INVALID);
        }
        return new Resolved(record, false);
    }

    private void enforceResendLimit(String emailHash) {
        AttemptCounterPort.Result result = counters.registerResend(RESEND_KEY_PREFIX + emailHash, settings.resend());
        switch (result.outcome()) {
            case LOCKED -> throw new AccountException(AccountErrorCode.LOCKED, result.lockedUntil());
            case TOO_MANY -> throw new AccountException(AccountErrorCode.TOO_MANY_ATTEMPTS, result.lockedUntil());
            case ALLOWED -> {
                // proceed
            }
        }
    }

    /** New nonce, new token, send, then save: a failed send saves nothing and the earlier link stays current. */
    private void sendNewLink(AccountRecord record) {
        String nonce = nonces.next();
        String token = tokens.issue(record.userId(), record.process(), nonce);
        try {
            AccountUser user = directory.getUser(record.userId());
            mailPort.sendVerification(new VerificationMail(
                    record.id(),
                    record.userId(),
                    record.process(),
                    user.email(),
                    user.firstName(),
                    user.locale(),
                    token));
        } catch (RuntimeException e) {
            LOGGER.warn("Verification email not sent, recordId={}, error={}", record.id(), kind(e));
            throw new AccountException(AccountErrorCode.SEND_FAILED);
        }
        repository.update(record.withNewLink(Hashing.sha256Hex(nonce), clock.instant()));
    }

    private void sendWelcome(AccountRecord record) {
        try {
            AccountUser user = directory.getUser(record.userId());
            mailPort.sendWelcome(new WelcomeMail(
                    record.id(), record.userId(), record.process(), user.email(), user.firstName(), user.locale()));
        } catch (RuntimeException e) {
            LOGGER.warn("Welcome email not sent, recordId={}, error={}", record.id(), kind(e));
        }
    }

    private void publish(Runnable publication, AccountRecord record) {
        try {
            publication.run();
        } catch (RuntimeException e) {
            LOGGER.warn("Event not published, recordId={}, error={}", record.id(), kind(e));
        }
    }

    private static AccountEvent eventOf(AccountRecord record) {
        return new AccountEvent(record.id(), record.process(), record.organizationId());
    }

    /** Exception class only: a message may carry an email or a token. */
    private static String kind(RuntimeException e) {
        return e.getClass().getSimpleName();
    }
}
