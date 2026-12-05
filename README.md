# boottech-account

Shared account-verification library for Boottech products: the generic half of signup, email verification and
invitation acceptance. Each product keeps its own routes, emails, tenant provisioning and password rule behind ports.

- Java 25, Spring Boot 4.1, Maven. PostgreSQL only.
- Group `com.boottech`, artifacts `boottech-account-<module>`, root package `com.boottech.account`.

| Module | Status | Role |
|---|---|---|
| `account-core` | built | Pure domain: verification record, signed link token (single current link), verify, accept invitation, neutral resend, cleanup, ports |
| `account-spring-boot-starter` | built | Auto-configuration of `AccountService` from `boottech.account.*`, default adapters (Keycloak, Redis counters, CloudEvents) |
| `account-jpa` | built | PostgreSQL persistence of the verification record, configurable table name, reference DDL (no migration) |
| `account-web` | built | The three public routes, defined once for every product, off by default |

## Starter

The product adds `boottech-account-spring-boot-starter` and provides three beans: `AccountTokenRepositoryPort`
(or adds `account-jpa`), `VerificationMailPort` and `TenantProvisioningPort`. Any other port it declares replaces
the default.

| Port | Default | Used when |
|---|---|---|
| `UserDirectoryPort` | `KeycloakUserDirectoryAdapter` (`boottech-iam` `UserIAMPort`, locale from the `locale` attribute) | a `UserIAMPort` bean exists; otherwise the product must provide one |
| `AttemptCounterPort` | `RedisAttemptCounter` (Lua scripts, keys `boottech:account:resend:<sha256>` / `boottech:account:attempt:<sha256>`, 24 h expiry) | a `StringRedisTemplate` bean exists; otherwise in memory, per node (WARN at startup) |
| `AccountEventPublisherPort` | `CloudEventAccountEventPublisher`: a Spring `AccountCloudEvent(type, json)`, the JSON being a CloudEvents envelope (`boottech-event-bus`) | always; the product forwards it to its transport |
| `PasswordPolicyPort` | not blank, 8 characters | always |
| `NonceGenerator`, `Clock` | UUID, `Clock.systemUTC()` | always |

```yaml
boottech:
  account:
    signing-key: ${ACCOUNT_SIGNING_KEY}          # >= 64 bytes; required outside the dev profile
    previous-signing-key:                        # validation only, during a rotation
    processes:                                   # open keys, no library default
      OWNER_REGISTRATION: { token-lifetime: 1h, unverified-ttl: 7d }
      USER_INVITATION:    { token-lifetime: 72h }
    resend:   { max-per-window: 5, window: 1h, lock-durations: 1m,5m,15m }   # defaults
    attempts: { max-failed: 5, lock-duration: 15m }                          # defaults
    counters: { key-prefix: "boottech:account:" }
    jpa:      { table-name: account_verification }                         # account-jpa
```

Startup fails on: missing `signing-key` outside `dev` (in `dev` an ephemeral key is generated), a key shorter than
64 bytes, no process, a process without `token-lifetime`.

CloudEvent types: `com.boottechnologies.account.verified`, `com.boottechnologies.account.invitation.accepted`;
source `/boottech-account`; subject = organization id; data = `{ recordId, process, organizationId }`, never an email or a token.

## account-jpa

Add `boottech-account-jpa` next to the starter: when JPA is configured and the product declares no
`AccountTokenRepositoryPort`, `JpaAccountTokenRepositoryAdapter` is registered.

1. The library runs **no migration**. Copy `ddl/account-verification-reference.sql` (in the jar) into the product's own
   schema tool, under the name set in `boottech.account.jpa.table-name` (default `account_verification`; GAMOS:
   `email_verification`), and grant it to the product's roles.
2. A product that declares `@EntityScan` adds `com.boottech.account.jpa` to it; otherwise nothing to do.

Columns: `id`, `user_id` (unique), `email_hash` (SHA-256 hex, unique, no clear email), `process`, `organization_id`,
`status` (`PENDING_VERIFICATION` / `ACTIVE`), `nonce_hash`, `last_sent_at`, `resend_count`, `created_on`,
`updated_on` (UTC `timestamp(6)`), `version`, `context` (jsonb). Index `(process, status, created_on)` for the cleanup.
Each call runs in a transaction (joining the caller's); a save with a stale `version` throws
`OptimisticLockingFailureException`, a duplicate user or email `DataIntegrityViolationException`.

## account-web

Add `boottech-account-web` (it brings the starter) and enable it:

```yaml
boottech:
  account:
    web:
      enabled: true                       # default false: no route at all
      base-path: /accounts                # required when enabled; starts with '/', no trailing '/'
      verify-process: OWNER_REGISTRATION  # must be a configured process
      accept-process: USER_INVITATION     # must be a configured process
```

| Method | Path | Body | Answers |
|---|---|---|---|
| POST | `{base-path}/verify-email` | `{ token }` | `200 { message }` (also for the same link again); `400` `ERROR_TOKEN_INVALID`, `ERROR_EMAIL_VERIFICATION_NOT_FOUND`, `ERROR_EMAIL_VERIFICATION_INVALID_STATE` |
| POST | `{base-path}/resend-verification` | `{ email, captchaToken? }` (captcha ignored) | `200` neutral `{ message }` for a known or unknown address, a failed send included; `429` `ERROR_EMAIL_VERIFICATION_LOCKED` (minutes left) / `_TOO_MANY_ATTEMPTS` (end of the lock) |
| POST | `{base-path}/accept-invitation` | `{ token, newPassword }` | `200 { message }` (also for the same link again); `400` `ERROR_TOKEN_INVALID`; `400` field error on `newPassword`; `429` after 5 failed attempts |

All three are `@NotIdempotent`. Errors are `boottech-core` exceptions rendered by the product's `BaseControllerAdvice`
(the library ships no advice); messages are resolved by the product's `Translator` (`messages*.properties` of
`boottech-core`). A concurrent save of the same record (`OptimisticLockingFailureException`) is retried once and
answers like a second click.

The product still: makes the paths public (inject `AccountWebPaths` and use `paths.toArray()` in its permit-all list),
declares them at the gateway, limits per IP, and writes no controller for these routes (it may keep them in its
OpenAPI contract without generating a controller from them, D16).

## Build

```bash
mvn -q -pl account-core -am verify
mvn -q verify                     # all modules; the *IT (Redis, PostgreSQL) need Docker
mvn -q install -DskipTests
```

See `CLAUDE.md` for the rules (package per module, isolation of `account-core`, no sensitive log).
