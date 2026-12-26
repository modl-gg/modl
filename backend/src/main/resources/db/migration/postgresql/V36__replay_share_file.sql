ALTER TABLE modl_replays ADD COLUMN share_storage_key VARCHAR(512) COLLATE "C";
CREATE INDEX modl_idx_replays_share_storage_key ON modl_replays (share_storage_key);
