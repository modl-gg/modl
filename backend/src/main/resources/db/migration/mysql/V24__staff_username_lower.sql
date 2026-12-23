DROP INDEX modl_uq_staff_username ON modl_staff;
ALTER TABLE modl_staff ADD COLUMN username_lower VARCHAR(64);
UPDATE modl_staff SET username_lower = REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(TRIM(username), 'A', 'a'), 'B', 'b'), 'C', 'c'), 'D', 'd'), 'E', 'e'), 'F', 'f'), 'G', 'g'), 'H', 'h'), 'I', 'i'), 'J', 'j'), 'K', 'k'), 'L', 'l'), 'M', 'm'), 'N', 'n'), 'O', 'o'), 'P', 'p'), 'Q', 'q'), 'R', 'r'), 'S', 's'), 'T', 't'), 'U', 'u'), 'V', 'v'), 'W', 'w'), 'X', 'x'), 'Y', 'y'), 'Z', 'z');
UPDATE modl_staff SET username = TRIM(username);
CREATE TABLE modl_staff_username_ranks (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    rename_rank BIGINT NOT NULL,
    partition_size BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE modl_staff_username_first (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE modl_staff_username_second (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE modl_staff_username_collisions (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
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
    SELECT modl_staff.id, CONCAT('_', CAST(modl_staff_username_ranks.rename_rank AS CHAR)) AS suffix, modl_staff.username_lower AS base_lower
    FROM modl_staff_username_ranks
    JOIN modl_staff ON modl_staff.id = modl_staff_username_ranks.id
) AS candidates
WHERE NOT EXISTS (
    SELECT 1 FROM modl_staff WHERE modl_staff.username_lower = CONCAT(SUBSTRING(candidates.base_lower, 1, 64 - CHAR_LENGTH(candidates.suffix)), candidates.suffix)
);
UPDATE modl_staff
JOIN modl_staff_username_first AS renames ON modl_staff.id = renames.id
SET
    modl_staff.username_lower = CONCAT(SUBSTRING(modl_staff.username_lower, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix),
    modl_staff.username = CONCAT(SUBSTRING(modl_staff.username, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix);
INSERT INTO modl_staff_username_second (id, suffix)
SELECT candidates.id, candidates.suffix FROM (
    SELECT modl_staff.id, CONCAT('_', CAST(modl_staff_username_ranks.rename_rank + modl_staff_username_ranks.partition_size - 1 AS CHAR)) AS suffix, modl_staff.username_lower AS base_lower
    FROM modl_staff_username_ranks
    JOIN modl_staff ON modl_staff.id = modl_staff_username_ranks.id
    WHERE NOT EXISTS (
        SELECT 1 FROM modl_staff_username_first WHERE modl_staff_username_first.id = modl_staff.id
    )
) AS candidates
WHERE NOT EXISTS (
    SELECT 1 FROM modl_staff WHERE modl_staff.username_lower = CONCAT(SUBSTRING(candidates.base_lower, 1, 64 - CHAR_LENGTH(candidates.suffix)), candidates.suffix)
);
UPDATE modl_staff
JOIN modl_staff_username_second AS renames ON modl_staff.id = renames.id
SET
    modl_staff.username_lower = CONCAT(SUBSTRING(modl_staff.username_lower, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix),
    modl_staff.username = CONCAT(SUBSTRING(modl_staff.username, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix);
INSERT INTO modl_staff_username_collisions (id, suffix)
SELECT id, CONCAT('_', lowered_id) FROM (
    SELECT modl_staff.id, LOWER(modl_staff.id) AS lowered_id, ROW_NUMBER() OVER (
        PARTITION BY modl_staff.username_lower
        ORDER BY CASE WHEN modl_staff_username_ranks.id IS NULL THEN 0 ELSE 1 END, modl_staff.created_at, modl_staff.id
    ) AS collision_rank
    FROM modl_staff
    LEFT JOIN modl_staff_username_ranks ON modl_staff_username_ranks.id = modl_staff.id
) AS ranked
WHERE collision_rank > 1;
UPDATE modl_staff
JOIN modl_staff_username_collisions AS renames ON modl_staff.id = renames.id
SET
    modl_staff.username_lower = CONCAT(SUBSTRING(modl_staff.username_lower, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix),
    modl_staff.username = CONCAT(SUBSTRING(modl_staff.username, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix);
DROP TABLE modl_staff_username_collisions;
DROP TABLE modl_staff_username_second;
DROP TABLE modl_staff_username_first;
DROP TABLE modl_staff_username_ranks;
ALTER TABLE modl_staff MODIFY COLUMN username_lower VARCHAR(64) NOT NULL;
CREATE UNIQUE INDEX modl_uq_staff_username_lower ON modl_staff (username_lower);
