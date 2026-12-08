/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.service;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.AcceptResult;
import com.boottech.account.core.model.AccountEvent;
import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.support.Fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountServiceAcceptInvitationTest {

    private static final String PASSWORD = "Str0ng-pass";

    private static AccountErrorCode codeOf(Runnable action) {
        try {
            action.run();
        } catch (AccountException e) {
            return e.getCode();
        }
        return null;
    }

    @Test
    void setsThePasswordEnablesAndVerifiesInOneCall() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();

        AcceptResult result = f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION);

        assertThat(result).isEqualTo(AcceptResult.ACCEPTED);
        assertThat(f.directory.passwords).containsEntry("u2", PASSWORD);
        assertThat(f.directory.enabled).containsExactly("u2");
        AccountRecord record = f.repository.byUser.get("u2");
        assertThat(record.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(record.nonceHash()).isNotNull();
        assertThat(f.mail.welcomes).hasSize(1);
        assertThat(f.events.accepted).containsExactly(new AccountEvent(link.recordId(), Fixture.INVITATION, "org-1"));
        assertThat(f.events.verified).isEmpty();
        assertThat(f.provisioning.calls).isEmpty();
    }

    @Test
    void aDirectoryFailureAtEitherStepLeavesItPendingAndTheSameLinkWorks() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();

        f.directory.failSetPassword = true;
        assertThatThrownBy(() -> f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isInstanceOf(IllegalStateException.class);
        assertThat(f.repository.byUser.get("u2").status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);

        f.directory.failSetPassword = false;
        f.directory.failEnable = true;
        assertThatThrownBy(() -> f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isInstanceOf(IllegalStateException.class);
        assertThat(f.repository.byUser.get("u2").status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(f.mail.welcomes).isEmpty();

        f.directory.failEnable = false;
        assertThat(f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isEqualTo(AcceptResult.ACCEPTED);
    }

    @Test
    void theSameLinkAgainIsAlreadyDoneWithoutChangingThePasswordOrSendingAnything() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();
        f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION);

        AcceptResult again = f.service.acceptInvitation(link.token(), "An0ther-pass", Fixture.INVITATION);

        assertThat(again).isEqualTo(AcceptResult.ALREADY_DONE);
        assertThat(f.directory.passwords).containsEntry("u2", PASSWORD);
        assertThat(f.mail.welcomes).hasSize(1);
        assertThat(f.events.accepted).hasSize(1);
    }

    @Test
    void forgedTokensCountAgainstNobodyAndNeverLockTheValidLink() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();
        String forged = new Fixture(Fixture.OTHER_KEY, null).tokens.issue("u2", Fixture.INVITATION, "n");

        for (int i = 0; i < 8; i++) {
            assertThat(codeOf(() -> f.service.acceptInvitation(forged, PASSWORD, Fixture.INVITATION)))
                    .isEqualTo(AccountErrorCode.TOKEN_INVALID);
        }

        assertThat(f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isEqualTo(AcceptResult.ACCEPTED);
    }

    @Test
    void fiveFailedAttemptsWithValidlySignedTokensLockTheSubjectEvenForTheValidLink() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();
        String oldNonce = f.tokens.issue("u2", Fixture.INVITATION, "not-the-current-nonce");

        for (int i = 0; i < 5; i++) {
            assertThat(codeOf(() -> f.service.acceptInvitation(oldNonce, PASSWORD, Fixture.INVITATION)))
                    .isEqualTo(AccountErrorCode.TOKEN_INVALID);
        }
        int reads = f.repository.reads;

        assertThatThrownBy(() -> f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isInstanceOfSatisfying(AccountException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(AccountErrorCode.TOO_MANY_ATTEMPTS);
                    assertThat(e.getLockedUntil()).isEqualTo(f.clock.instant().plusSeconds(15 * 60));
                });
        // counted before any lookup
        assertThat(f.repository.reads).isEqualTo(reads);
        assertThat(f.directory.enabled).isEmpty();

        f.clock.advance(Duration.ofMinutes(15));
        assertThat(f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isEqualTo(AcceptResult.ACCEPTED);
    }

    @Test
    void aPasswordPolicyRefusalIsNotCounted() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();

        for (int i = 0; i < 10; i++) {
            assertThat(codeOf(() -> f.service.acceptInvitation(link.token(), "short", Fixture.INVITATION)))
                    .isEqualTo(AccountErrorCode.INVALID_PASSWORD);
        }

        assertThat(f.directory.passwords).isEmpty();
        assertThat(f.repository.byUser.get("u2").status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION))
                .isEqualTo(AcceptResult.ACCEPTED);
    }

    @Test
    void everyBadTokenGivesTheSameTokenInvalid() {
        Fixture f = new Fixture();
        IssuedLink invitation = f.pendingInvitation();
        IssuedLink owner = f.pendingOwner();
        String forged = new Fixture(Fixture.OTHER_KEY, null).tokens.issue("u2", Fixture.INVITATION, "n");
        String unknownUser = f.tokens.issue("ghost", Fixture.INVITATION, "n");
        String wrongNonce = f.tokens.issue("u2", Fixture.INVITATION, "not-the-current-nonce");

        for (String token : new String[] {"garbage", "", forged, unknownUser, wrongNonce, owner.token()}) {
            assertThat(codeOf(() -> f.service.acceptInvitation(token, PASSWORD, Fixture.INVITATION)))
                    .as("token %s", token.isEmpty() ? "<empty>" : "bad")
                    .isEqualTo(AccountErrorCode.TOKEN_INVALID);
        }
        // an older link replaced by a resend
        f.service.resendForUser("u2");
        assertThat(codeOf(() -> f.service.acceptInvitation(invitation.token(), PASSWORD, Fixture.INVITATION)))
                .isEqualTo(AccountErrorCode.TOKEN_INVALID);
        assertThat(f.directory.passwords).isEmpty();
    }

    @Test
    void aSuccessResetsTheFailedCounter() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingInvitation();
        String forged = new Fixture(Fixture.OTHER_KEY, null).tokens.issue("u2", Fixture.INVITATION, "n");
        for (int i = 0; i < 4; i++) {
            codeOf(() -> f.service.acceptInvitation(forged, PASSWORD, Fixture.INVITATION));
        }
        f.service.acceptInvitation(link.token(), PASSWORD, Fixture.INVITATION);

        for (int i = 0; i < 4; i++) {
            assertThat(codeOf(() -> f.service.acceptInvitation(forged, PASSWORD, Fixture.INVITATION)))
                    .isEqualTo(AccountErrorCode.TOKEN_INVALID);
        }
    }

    @Test
    void anInvitationTokenIsRefusedByVerifyEmailAndAnOwnerTokenByAcceptInvitation() {
        Fixture f = new Fixture();
        IssuedLink invitation = f.pendingInvitation();
        IssuedLink owner = f.pendingOwner();

        assertThat(codeOf(() -> f.service.verify(invitation.token(), Fixture.OWNER)))
                .isEqualTo(AccountErrorCode.TOKEN_INVALID);
        assertThat(codeOf(() -> f.service.acceptInvitation(owner.token(), PASSWORD, Fixture.INVITATION)))
                .isEqualTo(AccountErrorCode.TOKEN_INVALID);
    }
}
