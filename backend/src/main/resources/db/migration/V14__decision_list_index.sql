-- V14: the payment monitoring list reads decisions newest first (GET /api/v1/payments).
create index screening_decision_decided_at_idx on screening_decision (decided_at desc);
