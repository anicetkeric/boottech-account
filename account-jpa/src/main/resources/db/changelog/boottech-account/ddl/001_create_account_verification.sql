-- boottech-account: one verification record per user. No clear email: only its SHA-256 (hex).
create table account_verification (
    id              uuid                        not null,
    user_id         varchar(64)                 not null,
    email_hash      varchar(64)                 not null,
    process         varchar(64)                 not null,
    organization_id varchar(64),
    status          varchar(32)                 not null,
    nonce_hash      varchar(64)                 not null,
    last_sent_at    timestamp(6) with time zone,
    resend_count    integer                     not null default 0,
    created_at      timestamp(6) with time zone not null,
    updated_at      timestamp(6) with time zone not null,
    version         bigint                      not null,
    context         jsonb                       not null default '{}'::jsonb,
    primary key (id),
    constraint uk_account_verification_user_id unique (user_id),
    constraint uk_account_verification_email_hash unique (email_hash),
    constraint ck_account_verification_status check (status in ('PENDING_VERIFICATION', 'ACTIVE'))
);
-- cleanup: pending records of a process older than its TTL, oldest first
create index idx_account_verification_cleanup on account_verification (process, status, created_at);
