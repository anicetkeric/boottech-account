-- boottech-account-jpa: reference DDL of the verification record (PostgreSQL).
--
-- The library runs NO migration. The product copies this table into its own schema tool (Liquibase...), under the
-- name it sets in boottech.account.jpa.table-name (default account_verification), and grants it to its roles.
-- The entity is validated against this shape (spring.jpa.hibernate.ddl-auto=validate works with it).
-- No clear email: only its SHA-256 hex. Product data goes in context (jsonb), never in a column.
create table account_verification (
    id              uuid         not null,
    user_id         varchar(64)  not null,
    email_hash      varchar(64)  not null,
    process         varchar(64)  not null,
    organization_id varchar(64),
    status          varchar(32)  not null,
    nonce_hash      varchar(64),
    last_sent_at    timestamp(6),
    resend_count    integer      not null default 0,
    created_on      timestamp(6) not null,
    updated_on      timestamp(6),
    version         bigint,
    context         jsonb,
    primary key (id),
    constraint uk_account_verification_user_id unique (user_id),
    constraint uk_account_verification_email_hash unique (email_hash),
    constraint ck_account_verification_status check (status in ('PENDING_VERIFICATION', 'ACTIVE'))
);
-- timestamps are UTC (the library converts Instant <-> UTC LocalDateTime)
-- cleanup: pending records of a process older than its TTL, oldest first
create index idx_account_verification_cleanup on account_verification (process, status, created_on);
