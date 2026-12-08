/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.AccountUser;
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
    void anAlreadyEnabledDirectoryUserIsNeverDeleted() {
        Fixture f = new Fixture();
        f.pending("enabled", "a@example.com", Fixture.OWNER);
        f.directory.users.put("enabled", new AccountUser("enabled", "a@example.com", "Ana", "fr", true));
        f.clock.advance(Duration.ofDays(8));
        List<String> seen = new ArrayList<>();

        int deleted = f.service.cleanupPending(Fixture.OWNER, record -> seen.add(record.userId()), 10);

        assertThat(deleted).isZero();
        assertThat(seen).isEmpty();
        assertThat(f.directory.deleted).isEmpty();
        assertThat(f.repository.byUser).containsKey("enabled");
    }

    @Test
    void aRecordThatTurnsActiveBetweenTheReadAndTheDeleteIsKept() {
        Fixture f = new Fixture();
        f.pending("racing", "a@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));
        f.directory.onGetUser = () -> {
            AccountRecord current = f.repository.byUser.get("racing");
            f.repository.update(current.withActive(f.clock.instant()));
            f.directory.onGetUser = null;
        };
        List<String> seen = new ArrayList<>();

        int deleted = f.service.cleanupPending(Fixture.OWNER, record -> seen.add(record.userId()), 10);

        assertThat(deleted).isZero();
        assertThat(seen).isEmpty();
        assertThat(f.directory.deleted).isEmpty();
        assertThat(f.repository.byUser.get("racing").status()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void aDeleterFailurePutsTheRowBack() {
        Fixture f = new Fixture();
        f.pending("a", "a@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));

        int deleted = f.service.cleanupPending(
                Fixture.OWNER,
                record -> {
                    throw new IllegalStateException("boom");
                },
                10);

        assertThat(deleted).isZero();
        assertThat(f.repository.byUser).containsKey("a");
        assertThat(f.repository.byUser.get("a").status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
    }

    @Test
    void moreSkippedRecordsThanTheBatchSizeDoNotStarveTheEligibleOnes() {
        Fixture f = new Fixture();
        for (String id : List.of("e1", "e2", "e3")) {
            f.pending(id, id + "@example.com", Fixture.OWNER);
            f.directory.users.put(id, new AccountUser(id, id + "@example.com", "Ana", "fr", true));
            f.clock.advance(Duration.ofMinutes(1));
        }
        f.pending("eligible", "z@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));

        int deleted = f.service.cleanupPending(Fixture.OWNER, null, 2);

        assertThat(deleted).isEqualTo(1);
        assertThat(f.directory.deleted).containsExactly("eligible");
        assertThat(f.repository.byUser.keySet()).containsExactlyInAnyOrder("e1", "e2", "e3");
    }

    @Test
    void aFailingLookupSkipsTheRecordAndKeepsIt() {
        Fixture f = new Fixture();
        f.pending("a", "a@example.com", Fixture.OWNER);
        f.clock.advance(Duration.ofDays(8));
        f.directory.failGetUser = true;
        List<String> seen = new ArrayList<>();

        assertThat(f.service.cleanupPending(Fixture.OWNER, record -> seen.add(record.userId()), 10))
                .isZero();
        assertThat(seen).isEmpty();
        assertThat(f.repository.byUser).containsKey("a");
    }

    @Test
    void aDirectoryUserThatIsGoneIsCleanedUp() {
        Fixture f = new Fixture();
        f.pending("gone", "a@example.com", Fixture.OWNER);
        f.directory.users.remove("gone");
        f.clock.advance(Duration.ofDays(8));
        List<String> seen = new ArrayList<>();

        int deleted = f.service.cleanupPending(Fixture.OWNER, record -> seen.add(record.userId()), 10);

        assertThat(deleted).isEqualTo(1);
        assertThat(seen).containsExactly("gone");
        assertThat(f.repository.byUser).doesNotContainKey("gone");
    }

    @Test
    void aGoneDirectoryUserWithTheDefaultDeleterRemovesTheRowAndDoesNotRestoreIt() {
        Fixture f = new Fixture();
        f.pending("gone", "a@example.com", Fixture.OWNER);
        f.directory.users.remove("gone");
        f.clock.advance(Duration.ofDays(8));

        assertThat(f.service.cleanupPending(Fixture.OWNER, null, 10)).isEqualTo(1);
        assertThat(f.repository.byUser).doesNotContainKey("gone");
    }

    @Test
    void consecutiveDirectoryFailuresStopTheRun() {
        Fixture f = new Fixture();
        for (int i = 0; i < 10; i++) {
            f.pending("u" + i, "u" + i + "@example.com", Fixture.OWNER);
        }
        f.clock.advance(Duration.ofDays(8));
        f.directory.failGetUser = true;
        int[] lookups = {0};
        f.directory.onGetUser = () -> lookups[0]++;

        assertThat(f.service.cleanupPending(Fixture.OWNER, null, 10)).isZero();
        assertThat(lookups[0]).isEqualTo(AccountService.MAX_CONSECUTIVE_FAILURES);
        assertThat(f.repository.byUser).hasSize(10);
    }

    @Test
    void recordsWhoseDeleterAlwaysFailsDoNotBlockTheEligibleOnesBehindThem() {
        Fixture f = new Fixture();
        for (String id : List.of("bad1", "bad2", "bad3", "good")) {
            f.pending(id, id + "@example.com", Fixture.OWNER);
            f.clock.advance(Duration.ofMinutes(1));
        }
        f.clock.advance(Duration.ofDays(8));
        PendingAccountDeleter deleter = record -> {
            if (record.userId().startsWith("bad")) {
                throw new IllegalStateException("boom");
            }
        };

        int deleted = f.service.cleanupPending(Fixture.OWNER, deleter, 10);

        assertThat(deleted).isEqualTo(1);
        assertThat(f.repository.byUser.keySet()).containsExactlyInAnyOrder("bad1", "bad2", "bad3");
    }

    @Test
    void aSuccessBetweenDirectoryFailuresResetsTheCounter() {
        Fixture f = new Fixture();
        int rows = 9;
        for (int i = 0; i < rows; i++) {
            f.pending("u" + i, "u" + i + "@example.com", Fixture.OWNER);
            f.clock.advance(Duration.ofMinutes(1));
        }
        f.clock.advance(Duration.ofDays(8));
        int[] lookups = {0};
        // lookups 1,2 fail, 3 ok, 4,5 fail, 6 ok, 7,8 fail, 9 ok: never 3 in a row
        f.directory.onGetUser = () -> {
            lookups[0]++;
            f.directory.failGetUser = lookups[0] % 3 != 0;
        };

        int deleted = f.service.cleanupPending(Fixture.OWNER, null, 20);

        assertThat(lookups[0]).isEqualTo(rows);
        assertThat(deleted).isEqualTo(3);
    }

    @Test
    void aRunExaminesAtMostTenBatchesOfRecords() {
        Fixture f = new Fixture();
        int batch = 2;
        int rows = AccountService.MAX_EXAMINED_PER_BATCH * batch + 5;
        for (int i = 0; i < rows; i++) {
            f.pending("u" + i, "u" + i + "@example.com", Fixture.OWNER);
            f.directory.users.put("u" + i, new AccountUser("u" + i, "u" + i + "@example.com", "Ana", "fr", true));
        }
        f.clock.advance(Duration.ofDays(8));
        int[] lookups = {0};
        f.directory.onGetUser = () -> lookups[0]++;

        assertThat(f.service.cleanupPending(Fixture.OWNER, null, batch)).isZero();
        assertThat(lookups[0]).isEqualTo(AccountService.MAX_EXAMINED_PER_BATCH * batch);
    }

    @Test
    void anUnknownProcessIsRefused() {
        Fixture f = new Fixture();

        assertThatThrownBy(() -> f.service.cleanupPending("NOPE", null, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
