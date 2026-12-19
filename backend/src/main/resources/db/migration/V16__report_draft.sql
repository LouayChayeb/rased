-- V16: the analyst's edited suspicious-activity report draft (US-21, FR-AST-02). One per case,
-- replaced on each save. Rased never sends it anywhere; filing is done by a person outside Rased.
create table case_report_draft (
    case_id    uuid        primary key references review_case (id),
    text       text        not null check (length(btrim(text)) > 0 and length(text) <= 20000),
    updated_by text        not null,
    updated_at timestamptz not null
);
