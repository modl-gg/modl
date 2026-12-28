CREATE TABLE modl_transcription_jobs (
    id VARCHAR(64) COLLATE "C" NOT NULL PRIMARY KEY,
    clip_id VARCHAR(64) COLLATE "C" NOT NULL,
    track_index INTEGER NOT NULL,
    lane VARCHAR(8) COLLATE "C" NOT NULL CHECK (lane IN ('REPORT', 'LIVE')),
    status VARCHAR(8) COLLATE "C" NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED', 'SKIPPED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    lease_expires_at BIGINT,
    provider VARCHAR(64) COLLATE "C",
    model VARCHAR(200) COLLATE "C",
    requested_by VARCHAR(8) COLLATE "C" NOT NULL CHECK (requested_by IN ('REPORT', 'STAFF', 'ON_OPEN')),
    requested_by_id VARCHAR(64) COLLATE "C",
    full_track BOOLEAN NOT NULL DEFAULT FALSE,
    error_code VARCHAR(64) COLLATE "C",
    submitted_ms BIGINT NOT NULL DEFAULT 0,
    reserved_ms BIGINT NOT NULL DEFAULT 0,
    requested_at BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT modl_fk_transcription_jobs_clip FOREIGN KEY (clip_id) REFERENCES modl_voice_clips (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX modl_uq_transcription_jobs_track ON modl_transcription_jobs (clip_id, track_index);
CREATE INDEX modl_idx_transcription_jobs_claim ON modl_transcription_jobs (lane, status, lease_expires_at, id);
CREATE INDEX modl_idx_transcription_jobs_requester ON modl_transcription_jobs (requested_by_id, requested_at, id);
CREATE INDEX modl_idx_transcription_jobs_settled ON modl_transcription_jobs (status, updated_at, id);

CREATE TABLE modl_voice_transcripts (
    clip_id VARCHAR(64) COLLATE "C" NOT NULL,
    track_index INTEGER NOT NULL,
    provider VARCHAR(64) COLLATE "C" NOT NULL,
    model VARCHAR(200) COLLATE "C" NOT NULL,
    language VARCHAR(16) COLLATE "C",
    segment_timestamps BOOLEAN NOT NULL,
    speech_probability BOOLEAN NOT NULL,
    model_transcriber BOOLEAN NOT NULL,
    full_track BOOLEAN NOT NULL DEFAULT FALSE,
    segments_json TEXT COLLATE "C" NOT NULL,
    created_at BIGINT NOT NULL,
    PRIMARY KEY (clip_id, track_index),
    CONSTRAINT modl_fk_voice_transcripts_clip FOREIGN KEY (clip_id) REFERENCES modl_voice_clips (id) ON DELETE CASCADE
);

CREATE TABLE modl_voice_clip_labels (
    clip_id VARCHAR(64) COLLATE "C" NOT NULL,
    track_index INTEGER NOT NULL,
    verdict VARCHAR(8) COLLATE "C" NOT NULL CHECK (verdict IN ('ABUSIVE', 'CLEAN', 'UNSURE')),
    notes VARCHAR(2000) COLLATE "C" NOT NULL DEFAULT '',
    labelled_by VARCHAR(100) COLLATE "C" NOT NULL,
    labelled_at BIGINT NOT NULL,
    PRIMARY KEY (clip_id, track_index),
    CONSTRAINT modl_fk_voice_clip_labels_clip FOREIGN KEY (clip_id) REFERENCES modl_voice_clips (id) ON DELETE CASCADE
);
