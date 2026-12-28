ALTER TABLE modl_instance_state ADD COLUMN rollout_version VARCHAR(64);
ALTER TABLE modl_instance_state ADD COLUMN rollout_release_json TEXT;
ALTER TABLE modl_instance_state ADD COLUMN rollout_started_at BIGINT;
ALTER TABLE modl_instance_state ADD COLUMN rollout_restarting BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE modl_instance_state ADD COLUMN rollout_continued BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE modl_instance_state ADD COLUMN server_update_attempt BIGINT NOT NULL DEFAULT 0;
ALTER TABLE modl_instance_state ADD COLUMN automatic_patches BOOLEAN NOT NULL DEFAULT FALSE;
