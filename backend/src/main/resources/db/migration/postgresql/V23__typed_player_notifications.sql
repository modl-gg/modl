ALTER TABLE modl_player_notifications
    ADD COLUMN type VARCHAR(64) COLLATE "C",
    ADD COLUMN message TEXT COLLATE "C",
    ADD COLUMN data_json TEXT COLLATE "C";
UPDATE modl_player_notifications
SET payload_json = regexp_replace(payload_json, '(?<!\\)((?:\\\\)*)\\u0000', '\1', 'g')
WHERE payload_json LIKE '%\\u0000%';
DELETE FROM modl_player_notifications
WHERE jsonb_typeof(payload_json::jsonb -> 'message') IS DISTINCT FROM 'string'
   OR btrim(payload_json::jsonb ->> 'message') = '';
UPDATE modl_player_notifications SET
    type = CASE
        WHEN jsonb_typeof(payload_json::jsonb -> 'type') = 'string'
            AND char_length(btrim(payload_json::jsonb ->> 'type')) BETWEEN 1 AND 64
        THEN btrim(payload_json::jsonb ->> 'type')
        ELSE 'NOTICE'
    END,
    message = payload_json::jsonb ->> 'message',
    data_json = CASE
        WHEN jsonb_typeof(payload_json::jsonb -> 'data') = 'object' THEN (payload_json::jsonb -> 'data')::text
    END;
ALTER TABLE modl_player_notifications
    ALTER COLUMN type SET NOT NULL,
    ALTER COLUMN message SET NOT NULL,
    DROP COLUMN payload_json;
