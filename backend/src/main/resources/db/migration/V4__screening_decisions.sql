-- V4: screening decisions and their evidence (US-10, FR-SCR-04, AC-US-10.1).
-- A decision is a record of what happened, so it is never changed or deleted: the same trigger
-- as the list tables refuses UPDATE, DELETE and TRUNCATE.

create table screening_decision (
    id             uuid primary key,
    -- One decision per payment (AC-US-07.1). No foreign key: the payment table belongs to the
    -- intake module, and modules do not reach into each other's tables.
    payment_id     uuid         not null unique,
    outcome        text         not null check (outcome in ('PASS', 'HOLD')),
    hold_reasons   text[]       not null default '{}',
    list_versions  text[]       not null,
    rule_version   text         not null,
    model_version  text         not null,
    risk_score     numeric(5, 4) not null check (risk_score between 0 and 1),
    decided_at     timestamptz  not null,
    -- A Hold always has a reason; a Pass never has one.
    check ((outcome = 'HOLD') = (cardinality(hold_reasons) > 0))
);

create table decision_evidence (
    id              uuid primary key,
    decision_id     uuid          not null references screening_decision (id),
    -- Position in the evidence list (best first), so it reads back in the same order.
    position        integer       not null check (position >= 0),
    party           text          not null check (party in ('DEBTOR', 'CREDITOR')),
    list_version    text          not null,
    list_entry_ref  text          not null,
    matched_name    text          not null,
    matched_tokens  text[]        not null,
    matcher_scores  jsonb         not null,
    name_score      numeric(5, 4) not null,
    adjustments     jsonb         not null,
    final_score     numeric(5, 4) not null,
    hit             boolean       not null,
    unique (decision_id, position)
);

create trigger screening_decision_immutable before update or delete on screening_decision
    for each row execute function rased_refuse_change();
create trigger decision_evidence_immutable before update or delete on decision_evidence
    for each row execute function rased_refuse_change();
create trigger screening_decision_no_truncate before truncate on screening_decision
    for each statement execute function rased_refuse_change();
create trigger decision_evidence_no_truncate before truncate on decision_evidence
    for each statement execute function rased_refuse_change();
