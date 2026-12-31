CREATE TABLE modl_appeal_codes (
    punishment_id VARCHAR(64) COLLATE "C" NOT NULL PRIMARY KEY,
    player_uuid VARCHAR(36) COLLATE "C" NOT NULL,
    code VARCHAR(16) COLLATE "C" NOT NULL,
    expires_at BIGINT NOT NULL
);
CREATE INDEX modl_idx_appeal_codes_player ON modl_appeal_codes (player_uuid, expires_at);
CREATE INDEX modl_idx_appeal_codes_expires ON modl_appeal_codes (expires_at);
