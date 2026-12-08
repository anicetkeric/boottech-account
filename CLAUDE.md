# CLAUDE.md

Guidance for Claude Code (and any agent) working in `boottech-account`.

## What this repository is

`boottech-account` is the shared **business** library for every Boottech product: the generic half of signup, email
verification and invitation acceptance (token, single current link, neutral resend, accept-invitation, cleanup of
never-verified accounts). It is a multi-module Maven library, not an application. PostgreSQL only. Spec:
`gamos-sdd/docs/specs/10-architecture/boottech-account.md`; first consumer: `account-verification`.

Stack: Java 25, Spring Boot 4.1 (as managed by `boottech-bom`), Maven 3.9+. Parent: `com.boottech:boottech-parent`
(imports `boottech-dependencies`, holds plugin versions and Spotless). Versions of third-party libraries come from
`boottech-bom`; ArchUnit is not managed there, hence `archunit.version` in the root pom.

## Commands

```bash
mvn -q -pl account-core -am verify   # unit tests + architecture test (+ Spotless check)
mvn -q verify                        # all modules (integration tests *IT need Docker)
mvn -q install -DskipTests           # put the -SNAPSHOT in ~/.m2 so gamos-api resolves it
mvn -q spotless:apply                # format before finishing
mvn versions:set -DnewVersion=<x.y.z> -DgenerateBackupPoms=false   # version bump
```

Needs a JDK 25 (`JAVA_HOME`). `boottech-parent` and `boottech-dependencies` must be installed in `~/.m2`
(`mvn -pl boottech-parent -am install` in `boottech-bom`).

## Modules

| Folder | Artifact | Content |
|---|---|---|
| `account-core` | `boottech-account-core` | Pure domain: record, token, rules, ports. Package `com.boottech.account.core` |
| `account-spring-boot-starter` | `boottech-account-spring-boot-starter` | Auto-configuration, `boottech.account.*`, Keycloak / Redis / CloudEvents adapters. Package `com.boottech.account.starter` |
| `account-jpa` | `boottech-account-jpa` | PostgreSQL adapter of `AccountTokenRepositoryPort`, table name configurable (default `account_verification`), reference DDL, no migration. Package `com.boottech.account.jpa` |
| `account-web` | `boottech-account-web` | The three public routes (`verify-email`, `resend-verification`, `accept-invitation`), off by default. Package `com.boottech.account.web` |

Artifacts are `boottech-account-<folder>`.

## Rules

- **One root package per module**: `com.boottech.account.<module>`. Never put classes of two modules in the same package.
- **`account-core` packages**: `model` (record, user, inputs/results, mails, events), `settings`, `service`
  (`AccountService`), `port` (+ the cleanup SPI), `token`, `crypto`, `error`, `memory`. No class in the root package;
  no cycle; `model`, `settings`, `crypto`, `error` depend on no other core package; only `service` uses `token`
  (`AccountCorePackagesTest`).
- **`account-core` imports no Spring, Keycloak, JPA, Hibernate, Redis or `boottech-*` class**: only ports. Enforced by
  `AccountCoreIsolationTest` (ArchUnit); do not weaken it.
- **No business logic of one product**: no `branch`, `garage`, `tenant`, `gamos`, chart of accounts, signup field in any class
  or property name (the only exception is the port name `TenantProvisioningPort` fixed by the spec). Product data goes
  in the opaque `context` map.
- **Never read `AppConstant.PUBLIC_TOKEN_SECRET`**; the signing key comes from configuration.
- **No sensitive log**: a log line carries a record id or a hash, never a token, a password or a clear email
  (`AccountLogSafetyTest`). Lombok `@Slf4j` generates `LOGGER` (`lombok.config`).
- The process is an open string key: the library ships no business default for it.
- Starter: every default adapter is `@ConditionalOnMissingBean` (the product's bean wins); `boottech-iam`,
  `boottech-data-redis` and `boottech-event-bus` are optional dependencies, used only when present. Invalid
  configuration fails at startup (`AccountSettingsFactory`), never at the first request.
- `account-jpa` declares no Spring Data repository (it would make Boot's repository auto-configuration back off in
  the product) and no `@EntityScan` (it would replace the product's): it uses `EntityManager` and adds its package to
  the auto-configuration packages. The library runs **no migration**: it ships `ddl/account-verification-reference.sql`,
  which the ITs apply as shipped before `ddl-auto=validate`.
- `account-web` ships **no** `@ControllerAdvice`: refusals become `boottech-core` exceptions (`AccountErrorTranslator`)
  rendered by the product's `BaseControllerAdvice`; messages are `MessageConstants` keys through `Translator`. No
  route unless `boottech.account.web.enabled=true` (`AccountWebIsolationTest`, `AccountWebAutoConfigurationTest`).
- The brief is `gamos-sdd/docs/specs/12-domain-security/account-verification.md` §13 (Parts L1–L3): read it before
  changing a module; it fixes names (`BootTechAccount*AutoConfiguration`), columns, Redis keys and the error mapping.
- Tests: `*Test` unit tests on in-memory ports, no container; `*IT` (failsafe) for Testcontainers.
- `boottech-bom` is read-only from this repository.
