-- V13: the anomaly model (US-19) can hold a payment too. Its hit is stored like a rule hit, with
-- the score and top reasons as the detail; the model version is screening_decision.model_version.
alter table decision_rule_hit drop constraint decision_rule_hit_rule_check;
alter table decision_rule_hit add constraint decision_rule_hit_rule_check
    check (rule in ('VELOCITY', 'STRUCTURING', 'NEW_HIGH_RISK_COUNTRY', 'ANOMALY'));
