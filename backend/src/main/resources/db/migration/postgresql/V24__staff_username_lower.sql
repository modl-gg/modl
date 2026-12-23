DROP INDEX modl_uq_staff_username;
ALTER TABLE modl_staff ADD COLUMN username_lower VARCHAR(64) COLLATE "C";
UPDATE modl_staff SET username_lower = translate(btrim(username, ' '), 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz');
UPDATE modl_staff SET username = btrim(username, ' ');
CREATE TABLE modl_staff_username_ranks (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    rename_rank BIGINT NOT NULL,
    partition_size BIGINT NOT NULL
);
CREATE TABLE modl_staff_username_first (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) COLLATE "C" NOT NULL
);
CREATE TABLE modl_staff_username_second (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) COLLATE "C" NOT NULL
);
CREATE TABLE modl_staff_username_collisions (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) COLLATE "C" NOT NULL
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
    SELECT 1 FROM modl_staff WHERE modl_staff.username_lower = substr(candidates.base_lower, 1, 64 - char_length(candidates.suffix)) || candidates.suffix
);
UPDATE modl_staff SET
    username = substr(modl_staff.username, 1, 64 - char_length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - char_length(renames.suffix)) || renames.suffix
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
    SELECT 1 FROM modl_staff WHERE modl_staff.username_lower = substr(candidates.base_lower, 1, 64 - char_length(candidates.suffix)) || candidates.suffix
);
UPDATE modl_staff SET
    username = substr(modl_staff.username, 1, 64 - char_length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - char_length(renames.suffix)) || renames.suffix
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
    username = substr(modl_staff.username, 1, 64 - char_length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - char_length(renames.suffix)) || renames.suffix
FROM modl_staff_username_collisions AS renames
WHERE renames.id = modl_staff.id;
DROP TABLE modl_staff_username_collisions;
DROP TABLE modl_staff_username_second;
DROP TABLE modl_staff_username_first;
DROP TABLE modl_staff_username_ranks;
ALTER TABLE modl_staff ALTER COLUMN username_lower SET NOT NULL;
CREATE UNIQUE INDEX modl_uq_staff_username_lower ON modl_staff (username_lower);
