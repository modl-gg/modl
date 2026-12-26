DROP INDEX modl_idx_live_outcomes_target;
CREATE INDEX modl_idx_live_outcomes_fingerprint ON modl_live_outcomes (fingerprint, decided_at, outcome_target, agreed);
