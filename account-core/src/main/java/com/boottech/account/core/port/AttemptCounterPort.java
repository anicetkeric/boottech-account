/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import java.time.Instant;
import java.util.Optional;

import com.boottech.account.core.settings.AttemptPolicy;
import com.boottech.account.core.settings.ResendPolicy;

/**
 * Atomic counters, keyed by a hash (never a clear email or token). Each method is one atomic step so that a Redis
 * adapter can run it as a single script. Entries expire 24 h after their last write.
 */
public interface AttemptCounterPort {

    enum Outcome {
        /** The request may proceed (and was counted for a resend). */
        ALLOWED,
        /** A lock is active. */
        LOCKED,
        /** This very request reached the limit and started a lock. */
        TOO_MANY
    }

    record Result(Outcome outcome, Instant lockedUntil) {
        public static Result allowed() {
            return new Result(Outcome.ALLOWED, null);
        }
    }

    /**
     * Resend counter: active lock gives LOCKED; a window older than the policy window restarts at 0; a count already at
     * the maximum starts the next lock and gives TOO_MANY; otherwise the count is incremented.
     */
    Result registerResend(String key, ResendPolicy policy);

    /** The end of the lock on the failed-attempt counter, empty when not locked. */
    Optional<Instant> failedAttemptLock(String key);

    /** Counts one failed attempt; reaching {@code maxFailed} locks the key for {@code lockDuration}. */
    void registerFailedAttempt(String key, AttemptPolicy policy);

    /** Clears the failed-attempt counter and its lock. */
    void resetFailedAttempts(String key);
}
