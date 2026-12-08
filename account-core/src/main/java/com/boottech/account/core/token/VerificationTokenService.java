/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.token;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import com.boottech.account.core.error.AccountErrorCode;
import com.boottech.account.core.error.AccountException;
import com.boottech.account.core.settings.AccountSettings;

/**
 * Signs and validates the link token: JWT HS512, claims {@code sub} (user id), {@code jti} (nonce), {@code process},
 * {@code iat}, {@code exp}. No email claim. The previous key validates only.
 */
public class VerificationTokenService {

    static final String CLAIM_PROCESS = "process";
    private static final String ALGORITHM = "HS512";

    private final AccountSettings settings;
    private final Clock clock;
    private final SecretKey signingKey;
    private final SecretKey previousKey;

    public VerificationTokenService(AccountSettings settings, Clock clock) {
        this.settings = settings;
        this.clock = clock;
        this.signingKey = Keys.hmacShaKeyFor(settings.signingKey().getBytes(StandardCharsets.UTF_8));
        this.previousKey = settings.previousSigningKey() == null
                ? null
                : Keys.hmacShaKeyFor(settings.previousSigningKey().getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException if the process is not configured */
    public String issue(String userId, String process, String nonce) {
        var lifetime = settings.process(process).tokenLifetime();
        var now = clock.instant();
        return Jwts.builder()
                .subject(userId)
                .id(nonce)
                .claim(CLAIM_PROCESS, process)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(lifetime)))
                .signWith(signingKey, Jwts.SIG.HS512)
                .compact();
    }

    /**
     * Validates signature (current key, then previous key), algorithm, expiry and that the {@code process} claim is a
     * configured one.
     *
     * @throws AccountException {@code TOKEN_INVALID} for every refusal, with no detail
     */
    public TokenClaims parse(String token) {
        if (token == null || token.isBlank()) {
            throw invalid();
        }
        Claims claims = parseWith(signingKey, token);
        if (claims == null && previousKey != null) {
            claims = parseWith(previousKey, token);
        }
        if (claims == null) {
            throw invalid();
        }
        String process = claims.get(CLAIM_PROCESS, String.class);
        if (claims.getSubject() == null || claims.getId() == null || !settings.knowsProcess(process)) {
            throw invalid();
        }
        return new TokenClaims(claims.getSubject(), claims.getId(), process);
    }

    /**
     * The {@code sub} of a token whose signature is valid (current key, then previous key), read to key the
     * failed-attempt counter. Reads nothing from the database or the directory. A forged, badly signed or expired token
     * gives empty, so it counts against nobody.
     */
    public Optional<String> verifiedSubject(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Claims claims = parseWith(signingKey, token);
        if (claims == null && previousKey != null) {
            claims = parseWith(previousKey, token);
        }
        String sub = claims == null ? null : claims.getSubject();
        return sub == null || sub.isBlank() ? Optional.empty() : Optional.of(sub);
    }

    private Claims parseWith(SecretKey key, String token) {
        try {
            Jws<Claims> jws = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);
            return ALGORITHM.equals(jws.getHeader().getAlgorithm()) ? jws.getPayload() : null;
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    private static AccountException invalid() {
        return new AccountException(AccountErrorCode.TOKEN_INVALID);
    }
}
