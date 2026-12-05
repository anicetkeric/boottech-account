# boottech-account

Shared account-verification library for Boottech products: the generic half of signup, email verification and
invitation acceptance. Each product keeps its own routes, emails, tenant provisioning and password rule behind ports.

- Java 25, Spring Boot 4.1, Maven. PostgreSQL only.
- Group `com.boottech`, artifacts `boottech-account-<module>`, root package `com.boottech.account`.

| Module | Status | Role |
|---|---|---|
| `account-core` | built | Pure domain: verification record, signed link token (single current link), verify, accept invitation, neutral resend, cleanup, ports |
| `account-spring-boot-starter` | built | Auto-configuration of `AccountService` from `boottech.account.*`, default adapters (Keycloak, Redis counters, CloudEvents) |

Later parts add `account-jpa` and `account-web`.

## Starter

The product adds `boottech-account-spring-boot-starter` and provides three beans: `AccountTokenRepositoryPort`
(or `account-jpa`, later), `VerificationMailPort` and `TenantProvisioningPort`. Any other port it declares replaces
the default.

| Port | Default | Used when |
|---|---|---|
| `UserDirectoryPort` | `KeycloakUserDirectoryAdapter` (`boottech-iam` `UserIAMPort`, locale from the `locale` attribute) | a `UserIAMPort` bean exists; otherwise the product must provide one |
| `AttemptCounterPort` | `RedisAttemptCounter` (Lua scripts, 24 h expiry) | a `StringRedisTemplate` bean exists; otherwise in memory, per node (WARN at startup) |
| `AccountEventPublisherPort` | `RedisCloudEventPublisher` (CloudEvents on `events.channel`, plus a Spring event) | `boottech.account.events.channel` is set; otherwise Spring `AccountApplicationEvent` only |
| `PasswordPolicyPort` | not blank, 8 characters | always |
| `NonceGenerator`, clock | UUID, `Clock.systemUTC()` (or the product's `Clock` bean) | always |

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
    events:   { channel: account-events, source: /boottech-account }         # channel optional
```

Startup fails on: missing `signing-key` outside `dev` (in `dev` an ephemeral key is generated), a key shorter than
64 bytes, no process, a process without `token-lifetime`, `events.channel` set without Redis or `boottech-event-bus`.

CloudEvent types: `com.boottechnologies.account.verified`, `com.boottechnologies.account.invitation.accepted`;
subject = organization id; data = `{ recordId, process, organizationId }`, never an email or a token.

## Build

```bash
mvn -q -pl account-core -am verify
mvn -q verify                     # all modules; RedisAttemptCounterIT needs Docker
mvn -q install -DskipTests
```

See `CLAUDE.md` for the rules (package per module, isolation of `account-core`, no sensitive log).
