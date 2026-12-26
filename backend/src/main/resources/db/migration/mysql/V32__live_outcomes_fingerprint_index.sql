DROP INDEX modl_idx_live_outcomes_target ON modl_live_outcomes;
CREATE INDEX modl_idx_live_outcomes_fingerprint ON modl_live_outcomes (fingerprint, decided_at, outcome_target, agreed);
