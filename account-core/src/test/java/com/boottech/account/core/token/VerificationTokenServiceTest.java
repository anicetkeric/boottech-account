/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.token;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.settings.AccountSettings;
import com.boottech.account.core.settings.ProcessSettings;
import com.boottech.account.core.support.Fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VerificationTokenServiceTest {

    private static void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        AccountException.class, e -> assertThat(e.getCode()).isEqualTo(AccountErrorCode.TOKEN_INVALID));
    }

    @Test
    void issuedTokenCarriesSubjectNonceAndProcessAndNoEmail() {
        Fixture f = new Fixture();
        String token = f.tokens.issue("u1", Fixture.OWNER, "nonce-1");

        TokenClaims claims = f.tokens.parse(token);

        assertThat(claims.userId()).isEqualTo("u1");
        assertThat(claims.nonce()).isEqualTo("nonce-1");
        assertThat(claims.process()).isEqualTo(Fixture.OWNER);
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        assertThat(payload).doesNotContain("email").doesNotContain("@");
        String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
        assertThat(header).contains("HS512");
    }

    @Test
    void forgedTokenSignedWithAnotherKeyIsInvalid() {
        Fixture f = new Fixture();
        Fixture attacker = new Fixture(Fixture.OTHER_KEY, null);
        String forged = attacker.tokens.issue("u1", Fixture.OWNER, "n");

        assertInvalid(() -> f.tokens.parse(forged));
    }

    @Test
    void expiredTokenIsInvalid() {
        Fixture f = new Fixture();
        String token = f.tokens.issue("u1", Fixture.OWNER, "n");

        f.clock.advance(Duration.ofHours(1).plusSeconds(1));

        assertInvalid(() -> f.tokens.parse(token));
    }

    @Test
    void lifetimeIsPerProcess() {
        Fixture f = new Fixture();
        String invitation = f.tokens.issue("u1", Fixture.INVITATION, "n");

        f.clock.advance(Duration.ofHours(2));

        assertThat(f.tokens.parse(invitation).process()).isEqualTo(Fixture.INVITATION);
    }

    @Test
    void tokenOfThePreviousKeyIsAcceptedForValidationOnly() {
        Fixture old = new Fixture(Fixture.OTHER_KEY, null);
        String oldToken = old.tokens.issue("u1", Fixture.OWNER, "n");
        Fixture rotated = new Fixture(Fixture.KEY, Fixture.OTHER_KEY);

        assertThat(rotated.tokens.parse(oldToken).userId()).isEqualTo("u1");
        // new tokens are signed with the current key: the old deployment cannot validate them
        String fresh = rotated.tokens.issue("u1", Fixture.OWNER, "n");
        assertInvalid(() -> old.tokens.parse(fresh));
        // without the previous key the old token is refused
        assertInvalid(() -> new Fixture().tokens.parse(oldToken));
    }

    @Test
    void tokenWithAnUnconfiguredProcessClaimIsInvalid() {
        Fixture f = new Fixture();
        AccountSettings other = new AccountSettings(
                Fixture.KEY, null, Map.of("OTHER_PROCESS", new ProcessSettings(Duration.ofHours(1), null)), null, null);
        String token = new VerificationTokenService(other, f.clock).issue("u1", "OTHER_PROCESS", "n");

        assertInvalid(() -> f.tokens.parse(token));
    }

    @Test
    void garbageIsInvalidAndVerifiedSubjectReadsOnlyValidlySignedTokens() {
        Fixture f = new Fixture();

        assertInvalid(() -> f.tokens.parse(null));
        assertInvalid(() -> f.tokens.parse(""));
        assertInvalid(() -> f.tokens.parse("not.a.jwt"));
        assertThat(f.tokens.verifiedSubject("garbage")).isEmpty();
        assertThat(f.tokens.verifiedSubject(null)).isEmpty();
        String forged = new Fixture(Fixture.OTHER_KEY, null).tokens.issue("u9", Fixture.OWNER, "n");
        assertThat(f.tokens.verifiedSubject(forged)).isEmpty();
        assertThat(f.tokens.verifiedSubject(f.tokens.issue("u9", Fixture.OWNER, "n")))
                .contains("u9");
    }

    @Test
    void issueForAnUnconfiguredProcessIsRefused() {
        Fixture f = new Fixture();

        assertThatThrownBy(() -> f.tokens.issue("u1", "NOPE", "n")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shortSigningKeyIsRefusedAtConstruction() {
        Map<String, ProcessSettings> processes = Map.of("P", new ProcessSettings(Duration.ofHours(1), null));

        assertThatThrownBy(() -> new AccountSettings("short", null, processes, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AccountSettings(Fixture.KEY, "short", processes, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
