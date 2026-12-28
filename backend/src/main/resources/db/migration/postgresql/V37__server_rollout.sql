ALTER TABLE modl_instance_state
    ADD COLUMN rollout_version VARCHAR(64) COLLATE "C",
    ADD COLUMN rollout_release_json TEXT COLLATE "C",
    ADD COLUMN rollout_started_at BIGINT,
    ADD COLUMN rollout_restarting BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN rollout_continued BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN server_update_attempt BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN automatic_patches BOOLEAN NOT NULL DEFAULT FALSE;
