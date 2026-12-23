CREATE TABLE modl_staff_rebuilt (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    username VARCHAR(64) NOT NULL,
    role_id VARCHAR(64),
    assigned_minecraft_uuid VARCHAR(36),
    assigned_minecraft_username VARCHAR(100),
    language VARCHAR(16) NOT NULL DEFAULT 'en',
    date_format VARCHAR(32) NOT NULL DEFAULT 'MMM D, YYYY',
    ticket_subscription_settings_json TEXT,
    two_factor_token_hash VARCHAR(255),
    two_factor_token_ip VARCHAR(64),
    two_factor_token_created_at BIGINT,
    two_factor_pending_delivery BOOLEAN NOT NULL DEFAULT FALSE,
    two_factor_session_ip VARCHAR(64),
    two_factor_session_expires_at BIGINT,
    last_seen_at BIGINT,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    username_lower VARCHAR(64) NOT NULL
);
INSERT INTO modl_staff_rebuilt (id, email, username, role_id, assigned_minecraft_uuid, assigned_minecraft_username, language, date_format, ticket_subscription_settings_json, two_factor_token_hash, two_factor_token_ip, two_factor_token_created_at, two_factor_pending_delivery, two_factor_session_ip, two_factor_session_expires_at, last_seen_at, created_at, updated_at, username_lower)
SELECT id, email, trim(username), role_id, assigned_minecraft_uuid, assigned_minecraft_username, language, date_format, ticket_subscription_settings_json, two_factor_token_hash, two_factor_token_ip, two_factor_token_created_at, two_factor_pending_delivery, two_factor_session_ip, two_factor_session_expires_at, last_seen_at, created_at, updated_at, lower(trim(username))
FROM modl_staff;
DROP TABLE modl_staff;
ALTER TABLE modl_staff_rebuilt RENAME TO modl_staff;
CREATE UNIQUE INDEX modl_uq_staff_email ON modl_staff (email);
CREATE UNIQUE INDEX modl_uq_staff_assigned_minecraft_uuid ON modl_staff (assigned_minecraft_uuid);
CREATE UNIQUE INDEX modl_uq_staff_two_factor_token_hash ON modl_staff (two_factor_token_hash);
CREATE INDEX modl_idx_staff_role ON modl_staff (role_id);
CREATE TABLE modl_staff_username_renames (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
);
CREATE TABLE modl_staff_username_collisions (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
);
INSERT INTO modl_staff_username_renames (id, suffix)
SELECT id, '_' || CAST(rename_rank AS TEXT) FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY username_lower ORDER BY created_at, id) AS rename_rank
    FROM modl_staff
) AS ranked
WHERE rename_rank > 1;
UPDATE modl_staff SET
    username = substr(trim(modl_staff.username), 1, 64 - length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - length(renames.suffix)) || renames.suffix
FROM modl_staff_username_renames AS renames
WHERE renames.id = modl_staff.id;
INSERT INTO modl_staff_username_collisions (id, suffix)
SELECT id, '_' || lower(id) FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY username_lower ORDER BY CASE WHEN EXISTS (
        SELECT 1 FROM modl_staff_username_renames AS renamed WHERE renamed.id = modl_staff.id
    ) THEN 1 ELSE 0 END, created_at, id) AS rename_rank
    FROM modl_staff
) AS ranked
WHERE rename_rank > 1;
UPDATE modl_staff SET
    username = substr(modl_staff.username, 1, 64 - length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - length(renames.suffix)) || renames.suffix
FROM modl_staff_username_collisions AS renames
WHERE renames.id = modl_staff.id;
DROP TABLE modl_staff_username_collisions;
DROP TABLE modl_staff_username_renames;
CREATE UNIQUE INDEX modl_uq_staff_username_lower ON modl_staff (username_lower);
