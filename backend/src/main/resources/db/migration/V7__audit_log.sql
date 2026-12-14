-- V7: tamper-evident audit log (US-24, FR-AUD-01, FR-AUD-02, ADR-0009), and the table where
-- Spring Modulith keeps published events until every listener has handled them.

-- Spring Modulith event publication registry (schema v2 from spring-modulith-events-jdbc 2.2).
-- A decision event is stored here in the decision's own transaction; the audit listener marks it
-- completed once the audit entry is written. Unfinished ones are re-sent after a restart.
create table event_publication (
    id                     uuid primary key,
    listener_id            text not null,
    event_type             text not null,
    serialized_event       text not null,
    publication_date       timestamptz not null,
    completion_date        timestamptz,
    status                 text,
    completion_attempts    integer,
    last_resubmission_date timestamptz
);
create index event_publication_serialized_event_hash_idx on event_publication using hash (serialized_event);
create index event_publication_by_completion_date_idx on event_publication (completion_date);

-- The audit chain. seq has no gaps: entry n+1 is only written after entry n, under a lock, so a
-- missing number means a deleted row. hash = SHA-256 over prev_hash and every other column
-- (AuditEntry.canonicalForm), so changing any value of any entry breaks the chain from there on.
create table audit_entry (
    seq            bigint primary key check (seq >= 1),
    event_type     text        not null,
    actor          text        not null,
    at             timestamptz not null,
    list_version   text        not null,
    rule_version   text        not null,
    model_version  text        not null,
    -- json, not jsonb: json keeps the exact text that was hashed.
    payload        json        not null,
    prev_hash      char(64)    not null,
    hash           char(64)    not null unique
);

create trigger audit_entry_immutable before update or delete on audit_entry
    for each row execute function rased_refuse_change();
create trigger audit_entry_no_truncate before truncate on audit_entry
    for each statement execute function rased_refuse_change();

-- Least privilege (AC-US-24.2): the app may only add and read entries. The trigger above stops
-- the table owner too; only a superuser who disables it can change a row, and the verifier then
-- names that row. The role exists in docker-compose (infra/postgres/init) and in the tests.
do $$
begin
    if exists (select 1 from pg_roles where rolname = 'rased_app') then
        revoke all on audit_entry from rased_app;
        grant select, insert on audit_entry to rased_app;
    end if;
end
$$;
