/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.support;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.boottech.account.core.memory.InMemoryAttemptCounter;
import com.boottech.account.core.model.CreateAccount;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.port.PasswordPolicyPort;
import com.boottech.account.core.service.AccountService;
import com.boottech.account.core.settings.AccountSettings;
import com.boottech.account.core.settings.AttemptPolicy;
import com.boottech.account.core.settings.ProcessSettings;
import com.boottech.account.core.settings.ResendPolicy;
import com.boottech.account.core.token.VerificationTokenService;

/** Wires {@link AccountService} on in-memory ports. */
public class Fixture {

    public static final String OWNER = "OWNER_REGISTRATION";
    public static final String INVITATION = "USER_INVITATION";
    public static final String KEY = "k".repeat(64);
    public static final String OTHER_KEY = "o".repeat(64);
    public static final String EMAIL = "Ana.Owner@Example.com";

    public final MutableClock clock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"));
    public final InMemoryRepository repository = new InMemoryRepository();
    public final Fakes.Mail mail = new Fakes.Mail();
    public final Fakes.Directory directory = new Fakes.Directory();
    public final Fakes.Provisioning provisioning = new Fakes.Provisioning();
    public final Fakes.Events events = new Fakes.Events();
    public final InMemoryAttemptCounter counters = new InMemoryAttemptCounter(clock);
    public final AccountSettings settings;
    public final VerificationTokenService tokens;
    public final AccountService service;

    public Fixture() {
        this(KEY, null);
    }

    public Fixture(String signingKey, String previousKey) {
        settings = new AccountSettings(
                signingKey,
                previousKey,
                Map.of(
                        OWNER, new ProcessSettings(Duration.ofHours(1), Duration.ofDays(7)),
                        INVITATION, new ProcessSettings(Duration.ofHours(72), Duration.ofDays(15))),
                ResendPolicy.defaults(),
                AttemptPolicy.defaults());
        tokens = new VerificationTokenService(settings, clock);
        service = new AccountService(
                repository,
                mail,
                provisioning,
                directory,
                counters,
                PasswordPolicyPort.minimal(),
                events,
                tokens,
                settings,
                clock,
                () -> UUID.randomUUID().toString());
    }

    /** A user created disabled in the directory plus its pending record; the link is not yet sent. */
    public IssuedLink pending(String userId, String email, String process) {
        directory.add(userId, email);
        return service.createPending(new CreateAccount(userId, email, process, "org-1", Map.of("k", "v")));
    }

    public IssuedLink pendingOwner() {
        return pending("u1", EMAIL, OWNER);
    }

    public IssuedLink pendingInvitation() {
        return pending("u2", "invited@example.com", INVITATION);
    }
}
