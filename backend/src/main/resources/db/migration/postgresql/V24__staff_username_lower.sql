DROP INDEX modl_uq_staff_username;
ALTER TABLE modl_staff ADD COLUMN username_lower VARCHAR(64) COLLATE "C";
UPDATE modl_staff SET username_lower = translate(btrim(username, ' '), 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz');
UPDATE modl_staff SET username = btrim(username, ' ');
CREATE TABLE modl_staff_username_renames (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) COLLATE "C" NOT NULL
);
CREATE TABLE modl_staff_username_collisions (
    id VARCHAR(36) COLLATE "C" NOT NULL PRIMARY KEY,
    suffix VARCHAR(40) COLLATE "C" NOT NULL
);
INSERT INTO modl_staff_username_renames (id, suffix)
SELECT id, '_' || CAST(rename_rank AS TEXT) FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY username_lower ORDER BY created_at, id) AS rename_rank
    FROM modl_staff
) AS ranked
WHERE rename_rank > 1;
UPDATE modl_staff SET
    username = substr(btrim(modl_staff.username, ' '), 1, 64 - char_length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - char_length(renames.suffix)) || renames.suffix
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
    username = substr(modl_staff.username, 1, 64 - char_length(renames.suffix)) || renames.suffix,
    username_lower = substr(modl_staff.username_lower, 1, 64 - char_length(renames.suffix)) || renames.suffix
FROM modl_staff_username_collisions AS renames
WHERE renames.id = modl_staff.id;
DROP TABLE modl_staff_username_collisions;
DROP TABLE modl_staff_username_renames;
ALTER TABLE modl_staff ALTER COLUMN username_lower SET NOT NULL;
CREATE UNIQUE INDEX modl_uq_staff_username_lower ON modl_staff (username_lower);
