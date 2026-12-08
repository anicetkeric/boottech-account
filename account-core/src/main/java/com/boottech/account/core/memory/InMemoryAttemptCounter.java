/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.memory;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.settings.AttemptPolicy;
import com.boottech.account.core.settings.ResendPolicy;

/** In-memory {@link AttemptCounterPort} for tests and single-node use. Not shared between processes. */
public class InMemoryAttemptCounter implements AttemptCounterPort {

    private static final class ResendState {
        int count;
        Instant windowStart;
        Instant lockedUntil;
        int locks;
    }

    private static final class FailedState {
        int count;
        Instant lockedUntil;
    }

    private final Clock clock;
    private final Map<String, ResendState> resends = new HashMap<>();
    private final Map<String, FailedState> failures = new HashMap<>();

    public InMemoryAttemptCounter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Result registerResend(String key, ResendPolicy policy) {
        Instant now = clock.instant();
        ResendState state = resends.computeIfAbsent(key, k -> new ResendState());
        if (state.lockedUntil != null && now.isBefore(state.lockedUntil)) {
            return new Result(Outcome.LOCKED, state.lockedUntil);
        }
        if (state.windowStart == null || !now.isBefore(state.windowStart.plus(policy.window()))) {
            state.windowStart = now;
            state.count = 0;
        }
        if (state.count >= policy.maxPerWindow()) {
            int step = Math.min(state.locks, policy.lockDurations().size() - 1);
            state.lockedUntil = now.plus(policy.lockDurations().get(step));
            state.locks++;
            return new Result(Outcome.TOO_MANY, state.lockedUntil);
        }
        state.count++;
        return Result.allowed();
    }

    @Override
    public synchronized Optional<Instant> failedAttemptLock(String key) {
        FailedState state = failures.get(key);
        if (state != null && state.lockedUntil != null && clock.instant().isBefore(state.lockedUntil)) {
            return Optional.of(state.lockedUntil);
        }
        return Optional.empty();
    }

    @Override
    public synchronized void registerFailedAttempt(String key, AttemptPolicy policy) {
        Instant now = clock.instant();
        FailedState state = failures.computeIfAbsent(key, k -> new FailedState());
        if (state.lockedUntil != null && !now.isBefore(state.lockedUntil)) {
            state.lockedUntil = null;
            state.count = 0;
        }
        state.count++;
        if (state.count >= policy.maxFailed()) {
            state.lockedUntil = now.plus(policy.lockDuration());
        }
    }

    @Override
    public synchronized void resetFailedAttempts(String key) {
        failures.remove(key);
    }
}
