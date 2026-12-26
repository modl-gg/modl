DROP TABLE modl_auth_codes;
CREATE TABLE modl_auth_codes (
    email VARCHAR(254) NOT NULL,
    purpose VARCHAR(32) NOT NULL,
    code_hash VARCHAR(255),
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    issued_at BIGINT,
    code_expires_at BIGINT,
    recent_failures INTEGER NOT NULL DEFAULT 0,
    failure_window_started_at BIGINT,
    expires_at BIGINT NOT NULL,
    PRIMARY KEY (email, purpose)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_auth_codes_expires ON modl_auth_codes (expires_at);
