ALTER TABLE modl_chat_logs
    ADD COLUMN blocked BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN rule_hits_json MEDIUMTEXT NULL;

CREATE TABLE modl_voice_logs (
    id BIGINT NOT NULL PRIMARY KEY,
    player_id VARCHAR(36) NOT NULL,
    username VARCHAR(64),
    server_name VARCHAR(64) NOT NULL DEFAULT '',
    kind VARCHAR(16) NOT NULL,
    started_at BIGINT NOT NULL,
    ended_at BIGINT NOT NULL,
    text TEXT,
    segment_clip_id VARCHAR(64)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_voice_logs_player ON modl_voice_logs (player_id, started_at, id);
CREATE INDEX modl_idx_voice_logs_started ON modl_voice_logs (started_at, id);

CREATE TABLE modl_automod_tickets (
    ticket_id VARCHAR(64) NOT NULL PRIMARY KEY,
    player_id VARCHAR(36) NOT NULL,
    outcome_target VARCHAR(64) NOT NULL,
    opened_at BIGINT NOT NULL,
    last_episode_at BIGINT NOT NULL,
    episode_count INTEGER NOT NULL DEFAULT 0,
    dropped_episodes INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT modl_fk_automod_tickets_ticket FOREIGN KEY (ticket_id) REFERENCES modl_tickets (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_automod_tickets_player ON modl_automod_tickets (player_id, outcome_target, ticket_id);
CREATE INDEX modl_idx_automod_tickets_opened ON modl_automod_tickets (opened_at, ticket_id);
CREATE INDEX modl_idx_automod_tickets_last_episode ON modl_automod_tickets (last_episode_at, ticket_id);

CREATE TABLE modl_automod_episodes (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    ticket_id VARCHAR(64) NOT NULL,
    player_id VARCHAR(36) NOT NULL,
    outcome_target VARCHAR(64) NOT NULL,
    source VARCHAR(8) NOT NULL CHECK (source IN ('CHAT', 'VOICE')),
    opened_at BIGINT NOT NULL,
    evidence_json MEDIUMTEXT NOT NULL,
    verdict_json MEDIUMTEXT,
    decision VARCHAR(16) NOT NULL CHECK (decision IN ('PENDING', 'AGREED', 'DISAGREED', 'UNREVIEWED')),
    decided_by VARCHAR(100),
    decided_at BIGINT,
    punishment_id VARCHAR(64),
    fingerprint VARCHAR(64) NOT NULL,
    version INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT modl_fk_automod_episodes_ticket FOREIGN KEY (ticket_id) REFERENCES modl_tickets (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_automod_episodes_ticket ON modl_automod_episodes (ticket_id, opened_at, id);
CREATE INDEX modl_idx_automod_episodes_player ON modl_automod_episodes (player_id, outcome_target, decision, id);
CREATE INDEX modl_idx_automod_episodes_punishment ON modl_automod_episodes (punishment_id);

CREATE TABLE modl_live_outcomes (
    id BIGINT NOT NULL PRIMARY KEY,
    outcome_target VARCHAR(64) NOT NULL,
    episode_id VARCHAR(64),
    agreed BOOLEAN NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    decided_at BIGINT NOT NULL,
    CONSTRAINT modl_fk_live_outcomes_episode FOREIGN KEY (episode_id) REFERENCES modl_automod_episodes (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_live_outcomes_target ON modl_live_outcomes (outcome_target, fingerprint, decided_at, id);
CREATE INDEX modl_idx_live_outcomes_decided ON modl_live_outcomes (decided_at, id);
CREATE INDEX modl_idx_live_outcomes_episode ON modl_live_outcomes (episode_id);

CREATE TABLE modl_live_watch (
    player_id VARCHAR(36) NOT NULL PRIMARY KEY,
    minecraft_uuid VARCHAR(36) NOT NULL,
    reason VARCHAR(200) NOT NULL,
    added_by VARCHAR(100) NOT NULL,
    added_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_live_watch_expires ON modl_live_watch (expires_at, player_id);
CREATE TABLE modl_live_watch_adds (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    staff_key VARCHAR(100) NOT NULL,
    added_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_live_watch_adds_staff ON modl_live_watch_adds (staff_key, added_at, id);
CREATE INDEX modl_idx_live_watch_adds_expires ON modl_live_watch_adds (expires_at, id);
