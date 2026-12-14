-- V12: behaviour rules (US-18, FR-MON-01..03, AC-US-18.4).
-- Each decision stores the version of the behaviour rules it used, next to the scoring rules
-- and model versions, so it can be replayed (ADR-0009). Decisions made before this migration
-- had no behaviour rules: 'none'.
alter table screening_decision add column monitoring_version text not null default 'none';

-- The rules that fired for a decision, in the order the rule set evaluates them. Immutable, like
-- the decision itself. "detail" is the analyst-facing explanation, never a name or an account.
create table decision_rule_hit (
    decision_id uuid    not null references screening_decision (id),
    position    integer not null check (position >= 0),
    rule        text    not null check (rule in ('VELOCITY', 'STRUCTURING', 'NEW_HIGH_RISK_COUNTRY')),
    detail      text    not null,
    primary key (decision_id, position)
);

create trigger decision_rule_hit_immutable before update or delete on decision_rule_hit
    for each row execute function rased_refuse_change();
create trigger decision_rule_hit_no_truncate before truncate on decision_rule_hit
    for each statement execute function rased_refuse_change();
