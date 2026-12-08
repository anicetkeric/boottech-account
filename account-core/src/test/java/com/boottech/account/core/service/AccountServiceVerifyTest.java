/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.service;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.crypto.Hashing;
import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.model.AccountEvent;
import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.CreateAccount;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.model.VerifyResult;
import com.boottech.account.core.support.Fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountServiceVerifyTest {

    private static void assertCode(Runnable action, AccountErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        AccountException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    @Test
    void createPendingStoresHashesOnlyAndTheFirstNonceInOneWrite() {
        Fixture f = new Fixture();

        IssuedLink link = f.pendingOwner();

        AccountRecord record = f.repository.byUser.get("u1");
        assertThat(f.repository.saves).isEqualTo(1);
        assertThat(record.id()).isEqualTo(link.recordId());
        assertThat(record.status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(record.emailHash()).isEqualTo(Hashing.emailHash("ana.owner@example.com"));
        assertThat(record.emailHash()).isEqualTo(Hashing.emailHash("  " + Fixture.EMAIL + " "));
        String nonce = f.tokens.parse(link.token()).nonce();
        assertThat(record.nonceHash()).isEqualTo(Hashing.sha256Hex(nonce)).isNotEqualTo(nonce);
        assertThat(record.lastSentAt()).isEqualTo(f.clock.instant());
        assertThat(record.resendCount()).isZero();
        assertThat(record.context()).isEqualTo(Map.of("k", "v"));
        assertThat(record.organizationId()).isEqualTo("org-1");
    }

    @Test
    void createPendingRefusesAnUnknownProcessAndADuplicate() {
        Fixture f = new Fixture();
        f.pendingOwner();

        assertThatThrownBy(() -> f.service.createPending(new CreateAccount("u9", "x@example.com", "NOPE", null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertCode(
                () -> f.service.createPending(new CreateAccount("u1", "other@example.com", Fixture.OWNER, null, null)),
                AccountErrorCode.INVALID_STATE);
        assertCode(
                () -> f.service.createPending(
                        new CreateAccount("u3", "ANA.OWNER@example.com ", Fixture.OWNER, null, null)),
                AccountErrorCode.INVALID_STATE);
    }

    @Test
    void deliverSendsTheLinkWithTheUserData() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();

        f.service.deliver(link);

        assertThat(f.mail.verifications).hasSize(1);
        var mail = f.mail.verifications.get(0);
        assertThat(mail.token()).isEqualTo(link.token());
        assertThat(mail.email()).isEqualTo(Fixture.EMAIL);
        assertThat(mail.recipientName()).isEqualTo("Ana");
        assertThat(mail.locale()).isEqualTo("fr");
        assertThat(mail.process()).isEqualTo(Fixture.OWNER);
        assertThat(mail.recordId()).isEqualTo(link.recordId());
    }

    @Test
    void deliverFailureIsSendFailedAndKeepsTheRecord() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.mail.failVerification = true;

        assertCode(() -> f.service.deliver(link), AccountErrorCode.SEND_FAILED);

        assertThat(f.repository.byUser).containsKey("u1");
        assertThat(f.repository.byUser.get("u1").status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
    }

    @Test
    void verifyEnablesTheUserActivatesTheRecordAndNotifies() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();

        VerifyResult result = f.service.verify(link.token(), Fixture.OWNER);

        assertThat(result).isEqualTo(VerifyResult.VERIFIED);
        assertThat(f.directory.enabled).containsExactly("u1");
        assertThat(f.repository.byUser.get("u1").status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(f.mail.welcomes).hasSize(1);
        assertThat(f.provisioning.calls).hasSize(1);
        assertThat(f.events.verified).containsExactly(new AccountEvent(link.recordId(), Fixture.OWNER, "org-1"));
    }

    @Test
    void secondClickWithTheCurrentTokenIsAlreadyVerifiedAndChangesNothing() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.service.verify(link.token(), Fixture.OWNER);
        int saves = f.repository.saves;

        assertThat(f.service.verify(link.token(), Fixture.OWNER)).isEqualTo(VerifyResult.ALREADY_VERIFIED);

        assertThat(f.repository.saves).isEqualTo(saves);
        assertThat(f.directory.enabled).hasSize(1);
        assertThat(f.mail.welcomes).hasSize(1);
        assertThat(f.provisioning.calls).hasSize(1);
        assertThat(f.events.verified).hasSize(1);
    }

    @Test
    void onlyTheLastLinkWorksAfterAResend() {
        Fixture f = new Fixture();
        IssuedLink first = f.pendingOwner();

        f.service.resendPublic(Fixture.EMAIL);
        String second = f.mail.lastToken();

        assertThat(second).isNotEqualTo(first.token());
        assertCode(() -> f.service.verify(first.token(), Fixture.OWNER), AccountErrorCode.TOKEN_INVALID);
        assertThat(f.service.verify(second, Fixture.OWNER)).isEqualTo(VerifyResult.VERIFIED);
        assertThat(f.service.verify(second, Fixture.OWNER)).isEqualTo(VerifyResult.ALREADY_VERIFIED);
        // the older one stays refused even once the account is active
        assertCode(() -> f.service.verify(first.token(), Fixture.OWNER), AccountErrorCode.TOKEN_INVALID);
        assertThat(f.repository.byUser.get("u1").resendCount()).isEqualTo(1);
    }

    @Test
    void aForgedTokenNeverReachesTheRepository() {
        Fixture f = new Fixture();
        f.pendingOwner();
        int readsBefore = f.repository.reads;
        String forged = new Fixture(Fixture.OTHER_KEY, null).tokens.issue("u1", Fixture.OWNER, "n");

        assertCode(() -> f.service.verify(forged, Fixture.OWNER), AccountErrorCode.TOKEN_INVALID);
        assertCode(() -> f.service.verify("garbage", Fixture.OWNER), AccountErrorCode.TOKEN_INVALID);

        assertThat(f.repository.reads).isEqualTo(readsBefore);
        assertThat(f.directory.enabled).isEmpty();
    }

    @Test
    void anExpiredTokenNeverReachesTheRepository() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        int readsBefore = f.repository.reads;
        f.clock.advance(Duration.ofHours(2));

        assertCode(() -> f.service.verify(link.token(), Fixture.OWNER), AccountErrorCode.TOKEN_INVALID);

        assertThat(f.repository.reads).isEqualTo(readsBefore);
    }

    @Test
    void theProcessClaimMustBeTheExpectedOneBeforeAnyLookup() {
        Fixture f = new Fixture();
        IssuedLink invitation = f.pendingInvitation();
        int readsBefore = f.repository.reads;

        assertCode(() -> f.service.verify(invitation.token(), Fixture.OWNER), AccountErrorCode.TOKEN_INVALID);

        assertThat(f.repository.reads).isEqualTo(readsBefore);
    }

    @Test
    void aValidTokenWithoutRecordIsNotFound() {
        Fixture f = new Fixture();
        String token = f.tokens.issue("ghost", Fixture.OWNER, "n");

        assertCode(() -> f.service.verify(token, Fixture.OWNER), AccountErrorCode.NOT_FOUND);
    }

    @Test
    void aDirectoryFailureLeavesTheRecordPendingAndTheSameLinkThenSucceeds() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.directory.failEnable = true;

        assertThatThrownBy(() -> f.service.verify(link.token(), Fixture.OWNER))
                .isInstanceOf(IllegalStateException.class);

        assertThat(f.repository.byUser.get("u1").status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(f.mail.welcomes).isEmpty();
        assertThat(f.events.verified).isEmpty();

        f.directory.failEnable = false;
        assertThat(f.service.verify(link.token(), Fixture.OWNER)).isEqualTo(VerifyResult.VERIFIED);
        assertThat(f.repository.byUser.get("u1").status()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void aWelcomeFailureLeavesTheRecordActive() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.mail.failWelcome = true;

        assertThat(f.service.verify(link.token(), Fixture.OWNER)).isEqualTo(VerifyResult.VERIFIED);

        assertThat(f.repository.byUser.get("u1").status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(f.provisioning.calls).hasSize(1);
        assertThat(f.events.verified).hasSize(1);
    }

    @Test
    void aProvisioningFailureLeavesTheRecordActive() {
        Fixture f = new Fixture();
        IssuedLink link = f.pendingOwner();
        f.provisioning.fail = true;

        assertThat(f.service.verify(link.token(), Fixture.OWNER)).isEqualTo(VerifyResult.VERIFIED);

        assertThat(f.repository.byUser.get("u1").status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(f.mail.welcomes).hasSize(1);
        assertThat(f.events.verified).hasSize(1);
        assertThat(f.service.verify(link.token(), Fixture.OWNER)).isEqualTo(VerifyResult.ALREADY_VERIFIED);
    }

    @Test
    void deleteByUserIdRemovesTheRecordAndIgnoresAnAbsentOne() {
        Fixture f = new Fixture();
        f.pendingOwner();

        f.service.deleteByUserId("u1");
        f.service.deleteByUserId("u1");

        assertThat(f.repository.byUser).isEmpty();
    }
}
