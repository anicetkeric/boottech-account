/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.crypto.Hashing;
import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.model.VerifyResult;
import com.boottech.account.core.port.AttemptCounterPort;
import com.boottech.account.core.support.Fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountServiceResendTest {

    private record Outcome(String code, Instant lockedUntil) {}

    private static Outcome resend(Fixture f, String email) {
        try {
            f.service.resendPublic(email);
            return new Outcome("OK", null);
        } catch (AccountException e) {
            return new Outcome(e.getCode().name(), e.getLockedUntil());
        }
    }

    /** 6 requests, then the escalating locks; returns the sequence as seen by the caller. */
    private static List<Outcome> escalation(Fixture f, String email) {
        List<Outcome> seen = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            seen.add(resend(f, email));
        }
        seen.add(resend(f, email)); // during the 1 min lock
        f.clock.advance(Duration.ofMinutes(1));
        seen.add(resend(f, email)); // lock ended, still 5 in the window: next lock, 5 min
        seen.add(resend(f, email));
        f.clock.advance(Duration.ofMinutes(5));
        seen.add(resend(f, email)); // 15 min
        seen.add(resend(f, email));
        f.clock.advance(Duration.ofMinutes(15));
        seen.add(resend(f, email)); // every later lock: 15 min
        return seen;
    }

    @Test
    void sixthResendInTheWindowIsRefusedThenLocksEscalateIdenticallyForKnownAndUnknownEmails() {
        Fixture known = new Fixture();
        known.pendingOwner();
        Fixture unknown = new Fixture();

        List<Outcome> knownSeen = escalation(known, Fixture.EMAIL);
        List<Outcome> unknownSeen = escalation(unknown, "nobody@example.com");

        assertThat(unknownSeen).isEqualTo(knownSeen);
        assertThat(knownSeen.subList(0, 5)).allMatch(o -> o.code().equals("OK"));
        Instant t0 = Instant.parse("2026-12-05T10:00:00Z");
        assertThat(knownSeen.get(5)).isEqualTo(new Outcome("TOO_MANY_ATTEMPTS", t0.plus(Duration.ofMinutes(1))));
        assertThat(knownSeen.get(6)).isEqualTo(new Outcome("LOCKED", t0.plus(Duration.ofMinutes(1))));
        Instant t1 = t0.plus(Duration.ofMinutes(1));
        assertThat(knownSeen.get(7)).isEqualTo(new Outcome("TOO_MANY_ATTEMPTS", t1.plus(Duration.ofMinutes(5))));
        assertThat(knownSeen.get(8)).isEqualTo(new Outcome("LOCKED", t1.plus(Duration.ofMinutes(5))));
        Instant t2 = t1.plus(Duration.ofMinutes(5));
        assertThat(knownSeen.get(9)).isEqualTo(new Outcome("TOO_MANY_ATTEMPTS", t2.plus(Duration.ofMinutes(15))));
        assertThat(knownSeen.get(10)).isEqualTo(new Outcome("LOCKED", t2.plus(Duration.ofMinutes(15))));
        Instant t3 = t2.plus(Duration.ofMinutes(15));
        assertThat(knownSeen.get(11)).isEqualTo(new Outcome("TOO_MANY_ATTEMPTS", t3.plus(Duration.ofMinutes(15))));
        // known address: the five allowed resends sent a mail; unknown address: nothing
        assertThat(known.mail.verifications).hasSize(5);
        assertThat(unknown.mail.verifications).isEmpty();
        assertThat(unknown.repository.saves).isZero();
    }

    @Test
    void theCounterIsReadBeforeAnyLookup() {
        Fixture f = new Fixture();
        f.pendingOwner();
        for (int i = 0; i < 6; i++) {
            resend(f, Fixture.EMAIL);
        }
        int reads = f.repository.reads;

        assertThat(resend(f, Fixture.EMAIL).code()).isEqualTo("LOCKED");

        assertThat(f.repository.reads).isEqualTo(reads);
    }

    @Test
    void theWindowRestartsAfterOneHour() {
        Fixture f = new Fixture();
        f.pendingOwner();
        for (int i = 0; i < 5; i++) {
            assertThat(resend(f, Fixture.EMAIL).code()).isEqualTo("OK");
        }

        f.clock.advance(Duration.ofHours(1).plusSeconds(1));

        assertThat(resend(f, Fixture.EMAIL).code()).isEqualTo("OK");
        assertThat(f.mail.verifications).hasSize(6);
    }

    @Test
    void aSendFailureOnThePublicResendReturnsNormallySavesNothingAndKeepsTheEarlierLink() {
        Fixture f = new Fixture();
        IssuedLink first = f.pendingOwner();
        AccountRecord before = f.repository.byUser.get("u1");
        int saves = f.repository.saves;
        f.mail.failVerification = true;

        f.service.resendPublic(Fixture.EMAIL);

        assertThat(f.repository.saves).isEqualTo(saves);
        assertThat(f.repository.byUser.get("u1")).isEqualTo(before);
        f.mail.failVerification = false;
        assertThat(f.service.verify(first.token(), Fixture.OWNER)).isEqualTo(VerifyResult.VERIFIED);
    }

    @Test
    void anActiveAccountIsAnsweredNeutrallyAndNothingIsSent() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.service.verify(link.token(), Fixture.OWNER);

        f.service.resendPublic(Fixture.EMAIL);

        assertThat(f.mail.verifications).isEmpty();
    }

    @Test
    void resendUpdatesTheRecordWithANewNonceTheCounterAndTheDate() {
        Fixture f = new Fixture();
        f.pendingOwner();
        String firstNonceHash = f.repository.byUser.get("u1").nonceHash();
        f.clock.advance(Duration.ofMinutes(3));

        f.service.resendPublic(" " + Fixture.EMAIL.toUpperCase() + " ");

        AccountRecord record = f.repository.byUser.get("u1");
        assertThat(record.nonceHash()).isNotEqualTo(firstNonceHash);
        assertThat(record.resendCount()).isEqualTo(1);
        assertThat(record.lastSentAt()).isEqualTo(f.clock.instant());
    }

    @Test
    void resendForUserOnAnActiveAccountIsAlreadyVerifiedWithNothingSentAndTheCounterUntouched() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.service.verify(link.token(), Fixture.OWNER);

        assertThatThrownBy(() -> f.service.resendForUser("u1"))
                .isInstanceOfSatisfying(
                        AccountException.class,
                        e -> assertThat(e.getCode()).isEqualTo(AccountErrorCode.ALREADY_VERIFIED));

        assertThat(f.mail.verifications).isEmpty();
        String key = "resend:" + Hashing.emailHash(Fixture.EMAIL);
        for (int i = 0; i < 5; i++) {
            assertThat(f.counters.registerResend(key, f.settings.resend()).outcome())
                    .isEqualTo(AttemptCounterPort.Outcome.ALLOWED);
        }
    }

    @Test
    void resendForUserUnknownIsNotFound() {
        Fixture f = new Fixture();

        assertThatThrownBy(() -> f.service.resendForUser("ghost"))
                .isInstanceOfSatisfying(
                        AccountException.class, e -> assertThat(e.getCode()).isEqualTo(AccountErrorCode.NOT_FOUND));
    }

    @Test
    void resendForUserSendsANewLinkAndSharesTheCounterWithThePublicResend() {
        Fixture f = new Fixture();
        IssuedLink first = f.pendingInvitation();

        for (int i = 0; i < 5; i++) {
            f.service.resendForUser("u2");
        }

        assertThat(f.mail.verifications).hasSize(5);
        assertThatThrownBy(() -> f.service.resendForUser("u2")).isInstanceOfSatisfying(AccountException.class, e -> {
            assertThat(e.getCode()).isEqualTo(AccountErrorCode.TOO_MANY_ATTEMPTS);
            assertThat(e.getLockedUntil()).isNotNull();
        });
        assertThat(resend(f, "invited@example.com").code()).isEqualTo("LOCKED");
        assertThatThrownBy(() -> f.service.verify(first.token(), Fixture.INVITATION))
                .isInstanceOf(AccountException.class);
    }

    @Test
    void resendForUserSendFailureThrows() {
        Fixture f = new Fixture();
        f.pendingInvitation();
        f.mail.failVerification = true;
        int saves = f.repository.saves;

        assertThatThrownBy(() -> f.service.resendForUser("u2"))
                .isInstanceOfSatisfying(
                        AccountException.class, e -> assertThat(e.getCode()).isEqualTo(AccountErrorCode.SEND_FAILED));

        assertThat(f.repository.saves).isEqualTo(saves);
    }
}
