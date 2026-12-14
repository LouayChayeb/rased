-- V8: cases (alerts) for held payments (US-13, FR-CAS-01). "case" is a reserved word, hence
-- review_case. Status changes (clear, escalate, approve) come with US-14 and US-15.

create table review_case (
    id            uuid primary key,
    -- One case per Hold decision (AC-US-13.1): a re-delivered event finds the row and stops.
    -- No foreign key to screening_decision: modules do not reach into each other's tables.
    decision_id   uuid          not null unique,
    payment_id    uuid          not null,
    status        text          not null
                  check (status in ('OPEN', 'IN_REVIEW', 'PENDING_APPROVAL', 'CLEARED', 'ESCALATED',
                                    'REPORT_DRAFTED')),
    risk_score    numeric(5, 4) not null check (risk_score between 0 and 1),
    hold_reasons  text[]        not null check (cardinality(hold_reasons) > 0),
    opened_at     timestamptz   not null,
    closed_at     timestamptz,
    assigned_to   text
);

-- The alert queue: open cases, highest risk first (AC-US-13.2).
create index review_case_queue_idx on review_case (status, risk_score desc, opened_at);
