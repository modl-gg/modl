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
CREATE TABLE modl_staff_username_ranks (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    rename_rank BIGINT NOT NULL,
    partition_size BIGINT NOT NULL
);
CREATE TABLE modl_staff_username_first (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
);
CREATE TABLE modl_staff_username_second (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
);
CREATE TABLE modl_staff_username_collisions (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
);
INSERT INTO modl_staff_username_ranks (id, rename_rank, partition_size)
SELECT id, rename_rank, partition_size FROM (
    SELECT id,
        ROW_NUMBER() OVER (PARTITION BY username_lower ORDER BY created_at, id) AS rename_rank,
        COUNT(*) OVER (PARTITION BY username_lower) AS partition_size
    FROM modl_staff
) AS ranked
WHERE rename_rank > 1;
INSERT INTO modl_staff_username_first (id, suffix)
SELECT candidates.id, candidates.suffix FROM (
    SELECT modl_staff.id, '_' || CAST(modl_staff_username_ranks.rename_rank AS TEXT) AS suffix, modl_staff.username_lower AS base_lower
    FROM modl_staff_username_ranks
    JOIN modl_staff ON modl_staff.id = modl_staff_username_ranks.id
) AS candidates
WHERE NOT EXISTS (
    SELECT 1 FROM modl_staff WHERE modl_staff.username_lower = substr(candidates.base_lower, 1, 64 - length(candidates.suffix)) || candidates.suffix
);
UPDATE modl_staff SET
    username = substr(modl_staff.username, 1, 64 - length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - length(renames.suffix)) || renames.suffix
FROM modl_staff_username_first AS renames
WHERE renames.id = modl_staff.id;
INSERT INTO modl_staff_username_second (id, suffix)
SELECT candidates.id, candidates.suffix FROM (
    SELECT modl_staff.id, '_' || CAST(modl_staff_username_ranks.rename_rank + modl_staff_username_ranks.partition_size - 1 AS TEXT) AS suffix, modl_staff.username_lower AS base_lower
    FROM modl_staff_username_ranks
    JOIN modl_staff ON modl_staff.id = modl_staff_username_ranks.id
    WHERE NOT EXISTS (
        SELECT 1 FROM modl_staff_username_first WHERE modl_staff_username_first.id = modl_staff.id
    )
) AS candidates
WHERE NOT EXISTS (
    SELECT 1 FROM modl_staff WHERE modl_staff.username_lower = substr(candidates.base_lower, 1, 64 - length(candidates.suffix)) || candidates.suffix
);
UPDATE modl_staff SET
    username = substr(modl_staff.username, 1, 64 - length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - length(renames.suffix)) || renames.suffix
FROM modl_staff_username_second AS renames
WHERE renames.id = modl_staff.id;
INSERT INTO modl_staff_username_collisions (id, suffix)
SELECT id, '_' || lowered_id FROM (
    SELECT modl_staff.id, lower(modl_staff.id) AS lowered_id, ROW_NUMBER() OVER (
        PARTITION BY modl_staff.username_lower
        ORDER BY CASE WHEN modl_staff_username_ranks.id IS NULL THEN 0 ELSE 1 END, modl_staff.created_at, modl_staff.id
    ) AS collision_rank
    FROM modl_staff
    LEFT JOIN modl_staff_username_ranks ON modl_staff_username_ranks.id = modl_staff.id
) AS ranked
WHERE collision_rank > 1;
UPDATE modl_staff SET
    username = substr(modl_staff.username, 1, 64 - length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - length(renames.suffix)) || renames.suffix
FROM modl_staff_username_collisions AS renames
WHERE renames.id = modl_staff.id;
DROP TABLE modl_staff_username_collisions;
DROP TABLE modl_staff_username_second;
DROP TABLE modl_staff_username_first;
DROP TABLE modl_staff_username_ranks;
CREATE UNIQUE INDEX modl_uq_staff_username_lower ON modl_staff (username_lower);
