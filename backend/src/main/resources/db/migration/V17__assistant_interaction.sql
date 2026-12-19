-- V17: every assistant answer, as it was given (T-5.9, FR-AUD-04, AC-US-20.4). Written before the
-- answer is returned; the audit chain gets a matching ASSISTANT_INTERACTION entry with the
-- SHA-256 of the prompt and of the answer, so an edit here would show against the chain.
create table assistant_interaction (
    id                uuid        primary key,
    case_id           uuid        not null,
    user_id           text        not null,
    task              text        not null check (task in ('EXPLAIN', 'DRAFT_REPORT')),
    question          text,
    prompt_system     text        not null,
    prompt_user       text        not null,
    prompt_hash       char(64)    not null,
    source_chunk_ids  uuid[]      not null,
    source_refs       text[]      not null,
    model_version     text        not null,
    answer            text        not null,
    dont_know         boolean     not null,
    injection_flagged boolean     not null,
    tokens_used       integer     not null check (tokens_used >= 0),
    at                timestamptz not null
);

create index assistant_interaction_case on assistant_interaction (case_id, at);
