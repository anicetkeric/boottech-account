/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.port.PendingAccountDeleter;
import com.boottech.account.core.support.Fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountServiceCleanupTest {

    @Test
    void deletesOnlyOldPendingRecordsOfThatProcess() {
        Fixture f = new Fixture();
        f.pending("old-pending", "a@example.com", Fixture.OWNER);
        IssuedLink verified = f.pending("old-active", "b@example.com", Fixture.OWNER);
        f.service.verify(verified.token(), Fixture.OWNER);
        f.pending("old-invitation", "c@example.com", Fixture.INVITATION);
        f.clock.advance(Duration.ofDays(8));
        f.pending("fresh-pending", "d@example.com", Fixture.OWNER);

        int deleted = f.service.cleanupPending(Fixture.OWNER, null, 10);

        assertThat(deleted).isEqualTo(1);
        assertThat(f.directory.deleted).containsExactly("old-pending");
        assertThat(f.repository.byUser.keySet())
                .containsExactlyInAnyOrder("old-active", "old-invitation", "fresh-pending");
        assertThat(f.repository.byUser.get("old-active").status()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void theInvitationTtlIsItsOwn() {
        Fixture f = new Fixture();
        f.pending("inv", "c@example.com", Fixture.INVITATION);
        f.clock.advance(Duration.ofDays(8));

        assertThat(f.service.cleanupPending(Fixture.INVITATION, null, 10)).isZero();

        f.clock.advance(Duration.ofDays(8));
        assertThat(f.service.cleanupPending(Fixture.INVITATION, null, 10)).isEqualTo(1);
    }

    @Test
    void aFailingRecordIsSkippedAndTheBatchContinues() {
        Fixture f = new Fixture();
        f.pending("first", "a@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofMinutes(1));
        f.pending("second", "b@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));
        List<String> seen = new ArrayList<>();
        PendingAccountDeleter deleter = record -> {
            seen.add(record.userId());
            if (record.userId().equals("first")) {
                throw new IllegalStateException("boom");
            }
        };

        int deleted = f.service.cleanupPending(Fixture.OWNER, deleter, 10);

        assertThat(deleted).isEqualTo(1);
        assertThat(seen).containsExactly("first", "second");
        assertThat(f.repository.byUser.keySet()).containsExactly("first");
    }

    @Test
    void theBatchSizeBoundsTheRun() {
        Fixture f = new Fixture();
        f.pending("a", "a@example.com", Fixture.OWNER);
        f.pending("b", "b@example.com", Fixture.OWNER);
        f.pending("c", "c@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));

        assertThat(f.service.cleanupPending(Fixture.OWNER, null, 2)).isEqualTo(2);
        assertThat(f.repository.byUser).hasSize(1);
    }

    @Test
    void aDirectoryFailureKeepsTheRecordForTheNextRun() {
        Fixture f = new Fixture();
        f.pending("a", "a@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));
        f.directory.failDelete = true;

        assertThat(f.service.cleanupPending(Fixture.OWNER, null, 10)).isZero();
        assertThat(f.repository.byUser).containsKey("a");
    }

    @Test
    void anUnknownProcessIsRefused() {
        Fixture f = new Fixture();

        assertThatThrownBy(() -> f.service.cleanupPending("NOPE", null, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
