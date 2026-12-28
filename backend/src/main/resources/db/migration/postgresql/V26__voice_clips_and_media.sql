CREATE TABLE modl_voice_clips (
    id VARCHAR(64) COLLATE "C" NOT NULL PRIMARY KEY,
    target_uuid VARCHAR(36) COLLATE "C" NOT NULL,
    target_name VARCHAR(64) COLLATE "C",
    server_name VARCHAR(64) COLLATE "C" NOT NULL,
    mc_version VARCHAR(32) COLLATE "C",
    file_size BIGINT NOT NULL DEFAULT 0,
    duration_ms INTEGER NOT NULL DEFAULT 0,
    track_count INTEGER NOT NULL DEFAULT 0,
    storage_key VARCHAR(512) COLLATE "C",
    status VARCHAR(16) COLLATE "C" NOT NULL CHECK (status IN ('PENDING', 'COMPLETE', 'FAILED')),
    format_version INTEGER,
    sha256 VARCHAR(64) COLLATE "C",
    uploader_key_id VARCHAR(36) COLLATE "C",
    uploader_scope VARCHAR(16) COLLATE "C" NOT NULL CHECK (uploader_scope IN ('FULL', 'BEHIND_PROXY')),
    capture_request_id VARCHAR(64) COLLATE "C",
    reason VARCHAR(16) COLLATE "C" NOT NULL CHECK (reason IN ('REPORT', 'STAFF', 'LIVE_FLAG')),
    requester_kind VARCHAR(16) COLLATE "C" NOT NULL CHECK (requester_kind IN ('CORE', 'BACKEND')),
    requester_id VARCHAR(64) COLLATE "C",
    voice_plugin VARCHAR(32) COLLATE "C" NOT NULL CHECK (voice_plugin IN ('SIMPLE_VOICE_CHAT', 'PLASMO_VOICE')),
    voice_plugin_version VARCHAR(32) COLLATE "C",
    preserved_by VARCHAR(64) COLLATE "C",
    preserved_reason VARCHAR(500) COLLATE "C",
    preserved_at BIGINT,
    minimized_at BIGINT,
    validation_lease_expires_at BIGINT,
    share_storage_key VARCHAR(512) COLLATE "C",
    created_at BIGINT NOT NULL
);
CREATE INDEX modl_idx_voice_clips_status_created ON modl_voice_clips (status, created_at, id);
CREATE INDEX modl_idx_voice_clips_target_created ON modl_voice_clips (target_uuid, created_at, id);
CREATE INDEX modl_idx_voice_clips_storage_key ON modl_voice_clips (storage_key);
CREATE INDEX modl_idx_voice_clips_share_storage_key ON modl_voice_clips (share_storage_key);
CREATE INDEX modl_idx_voice_clips_requester ON modl_voice_clips (requester_id, id);

CREATE TABLE modl_voice_clip_speakers (
    clip_id VARCHAR(64) COLLATE "C" NOT NULL,
    track_index INTEGER NOT NULL,
    speaker_uuid VARCHAR(36) COLLATE "C" NOT NULL,
    role VARCHAR(16) COLLATE "C" NOT NULL CHECK (role IN ('TARGET', 'REPORTER', 'CONTEXT')),
    speech_ms INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (clip_id, track_index),
    CONSTRAINT modl_fk_voice_clip_speakers_clip FOREIGN KEY (clip_id) REFERENCES modl_voice_clips (id) ON DELETE CASCADE
);
CREATE INDEX modl_idx_voice_clip_speakers_speaker ON modl_voice_clip_speakers (speaker_uuid, clip_id);

CREATE TABLE modl_ticket_media (
    ticket_id VARCHAR(64) COLLATE "C" NOT NULL,
    media_kind VARCHAR(16) COLLATE "C" NOT NULL CHECK (media_kind IN ('REPLAY', 'VOICE')),
    media_id VARCHAR(64) COLLATE "C" NOT NULL,
    attached_at BIGINT NOT NULL,
    PRIMARY KEY (ticket_id, media_kind, media_id),
    CONSTRAINT modl_fk_ticket_media_ticket FOREIGN KEY (ticket_id) REFERENCES modl_tickets (id) ON DELETE CASCADE
);
CREATE INDEX modl_idx_ticket_media_media ON modl_ticket_media (media_kind, media_id);

INSERT INTO modl_ticket_media (ticket_id, media_kind, media_id, attached_at)
SELECT id, 'REPLAY', replay_id, created_at FROM modl_tickets WHERE replay_id IS NOT NULL AND replay_id <> '';

UPDATE modl_tickets SET replay_url = NULL WHERE replay_id IS NOT NULL AND replay_id <> ''
    AND (replay_url NOT LIKE '%://%' OR replay_id IN (SELECT id FROM modl_replays));
DROP INDEX modl_idx_tickets_replay;
ALTER TABLE modl_tickets DROP COLUMN replay_id;

CREATE TABLE modl_media_shares (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    kind VARCHAR(16) COLLATE "C" NOT NULL CHECK (kind IN ('REPLAY', 'VOICE')),
    media_id VARCHAR(64) COLLATE "C" NOT NULL,
    token_hash VARCHAR(64) COLLATE "C" NOT NULL,
    created_by VARCHAR(64) COLLATE "C" NOT NULL,
    created_at BIGINT NOT NULL,
    expires_at BIGINT,
    revoked_at BIGINT,
    view_count BIGINT NOT NULL DEFAULT 0,
    last_viewed_at BIGINT
);
CREATE UNIQUE INDEX modl_uq_media_shares_token_hash ON modl_media_shares (token_hash);
CREATE INDEX modl_idx_media_shares_media ON modl_media_shares (kind, media_id, created_at, id);

INSERT INTO modl_media_shares (id, kind, media_id, token_hash, created_by, created_at, expires_at, revoked_at, view_count, last_viewed_at)
SELECT id, 'REPLAY', replay_id, token_hash, created_by, created_at, expires_at, revoked_at, view_count, last_viewed_at FROM modl_replay_shares;

DROP TABLE modl_replay_shares;

CREATE TABLE modl_media_access (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    staff_id VARCHAR(64) COLLATE "C" NOT NULL,
    staff_name VARCHAR(64) COLLATE "C" NOT NULL,
    media_kind VARCHAR(16) COLLATE "C" NOT NULL CHECK (media_kind IN ('REPLAY', 'VOICE')),
    media_id VARCHAR(64) COLLATE "C" NOT NULL,
    access_kind VARCHAR(16) COLLATE "C" NOT NULL CHECK (access_kind IN ('PLAY', 'DOWNLOAD', 'TRANSCRIPT')),
    accessed_at BIGINT NOT NULL
);
CREATE INDEX modl_idx_media_access_media ON modl_media_access (media_kind, media_id, accessed_at, id);
CREATE INDEX modl_idx_media_access_time ON modl_media_access (accessed_at, id);

ALTER TABLE modl_players ADD COLUMN voice_exempt_at BIGINT;
ALTER TABLE modl_players ADD COLUMN voice_exempt_by VARCHAR(64) COLLATE "C";
