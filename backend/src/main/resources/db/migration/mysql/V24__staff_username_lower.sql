DROP INDEX modl_uq_staff_username ON modl_staff;
ALTER TABLE modl_staff ADD COLUMN username_lower VARCHAR(64);
UPDATE modl_staff SET username_lower = REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(TRIM(username), 'A', 'a'), 'B', 'b'), 'C', 'c'), 'D', 'd'), 'E', 'e'), 'F', 'f'), 'G', 'g'), 'H', 'h'), 'I', 'i'), 'J', 'j'), 'K', 'k'), 'L', 'l'), 'M', 'm'), 'N', 'n'), 'O', 'o'), 'P', 'p'), 'Q', 'q'), 'R', 'r'), 'S', 's'), 'T', 't'), 'U', 'u'), 'V', 'v'), 'W', 'w'), 'X', 'x'), 'Y', 'y'), 'Z', 'z');
UPDATE modl_staff SET username = TRIM(username);
CREATE TABLE modl_staff_username_renames (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE modl_staff_username_collisions (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
INSERT INTO modl_staff_username_renames (id, suffix)
SELECT id, CONCAT('_', CAST(rename_rank AS CHAR)) FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY username_lower ORDER BY created_at, id) AS rename_rank
    FROM modl_staff
) AS ranked
WHERE rename_rank > 1;
UPDATE modl_staff
JOIN modl_staff_username_renames AS renames ON modl_staff.id = renames.id
SET
    modl_staff.username_lower = CONCAT(SUBSTRING(modl_staff.username_lower, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix),
    modl_staff.username = CONCAT(SUBSTRING(TRIM(modl_staff.username), 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix);
INSERT INTO modl_staff_username_collisions (id, suffix)
SELECT id, CONCAT('_', LOWER(id)) FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY username_lower ORDER BY CASE WHEN EXISTS (
        SELECT 1 FROM modl_staff_username_renames AS renamed WHERE renamed.id = modl_staff.id
    ) THEN 1 ELSE 0 END, created_at, id) AS rename_rank
    FROM modl_staff
) AS ranked
WHERE rename_rank > 1;
UPDATE modl_staff
JOIN modl_staff_username_collisions AS renames ON modl_staff.id = renames.id
SET
    modl_staff.username_lower = CONCAT(SUBSTRING(modl_staff.username_lower, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix),
    modl_staff.username = CONCAT(SUBSTRING(modl_staff.username, 1, 64 - CHAR_LENGTH(renames.suffix)), renames.suffix);
DROP TABLE modl_staff_username_collisions;
DROP TABLE modl_staff_username_renames;
ALTER TABLE modl_staff MODIFY COLUMN username_lower VARCHAR(64) NOT NULL;
CREATE UNIQUE INDEX modl_uq_staff_username_lower ON modl_staff (username_lower);
