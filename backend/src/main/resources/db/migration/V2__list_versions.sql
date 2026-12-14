-- V2: sanctions list versions (US-01, FR-LST-02, ADR-0006).
-- Versions, their raw files, entries and aliases are immutable: a trigger refuses UPDATE and
-- DELETE (AC-US-01.4). Only list_current, the "which version is in use" pointer, can change.

create table list_version (
    id               uuid primary key,
    source           text        not null check (source in ('OFAC_SDN', 'UN_CONSOLIDATED')),
    sequence         bigint      not null check (sequence >= 1),
    checksum_sha256  char(64)    not null,
    source_url       text        not null,
    downloaded_at    timestamptz not null,
    entry_count      integer     not null check (entry_count >= 1),
    unique (source, sequence)
);

-- Raw file as downloaded, kept so any version can be re-parsed or inspected later.
create table list_version_file (
    list_version_id uuid primary key references list_version (id),
    content         bytea not null
);

create table list_entry (
    id              uuid primary key,
    list_version_id uuid    not null references list_version (id),
    source_ref      text    not null,
    entity_type     text    not null check (entity_type in ('INDIVIDUAL', 'ENTITY', 'VESSEL', 'AIRCRAFT')),
    primary_name    text    not null,
    date_of_birth   date,
    birth_year      integer,
    nationalities   text[]  not null default '{}'
);
create index list_entry_version_idx on list_entry (list_version_id);

create table list_alias (
    id            uuid primary key,
    list_entry_id uuid not null references list_entry (id),
    alias         text not null
);
create index list_alias_entry_idx on list_alias (list_entry_id);

create table list_current (
    source          text primary key check (source in ('OFAC_SDN', 'UN_CONSOLIDATED')),
    list_version_id uuid        not null references list_version (id),
    switched_at     timestamptz not null
);
create index list_current_version_idx on list_current (list_version_id);

create function rased_refuse_change() returns trigger
    language plpgsql as
$$
begin
    raise exception 'table % is immutable: % refused', tg_table_name, tg_op
        using errcode = 'restrict_violation';
end;
$$;

create trigger list_version_immutable before update or delete on list_version
    for each row execute function rased_refuse_change();
create trigger list_version_file_immutable before update or delete on list_version_file
    for each row execute function rased_refuse_change();
create trigger list_entry_immutable before update or delete on list_entry
    for each row execute function rased_refuse_change();
create trigger list_alias_immutable before update or delete on list_alias
    for each row execute function rased_refuse_change();
-- TRUNCATE skips row triggers, so refuse it with a statement trigger.
create trigger list_version_no_truncate before truncate on list_version
    for each statement execute function rased_refuse_change();
create trigger list_entry_no_truncate before truncate on list_entry
    for each statement execute function rased_refuse_change();
