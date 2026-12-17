ALTER TABLE modl_player_notifications
    ADD COLUMN type VARCHAR(64) NULL,
    ADD COLUMN message MEDIUMTEXT NULL,
    ADD COLUMN data_json MEDIUMTEXT NULL;
DELETE FROM modl_player_notifications
WHERE COALESCE(JSON_TYPE(JSON_EXTRACT(payload_json, '$.message')), '') <> 'STRING'
   OR TRIM(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.message'))) = '';
UPDATE modl_player_notifications SET
    type = CASE
        WHEN COALESCE(JSON_TYPE(JSON_EXTRACT(payload_json, '$.type')), '') = 'STRING'
            AND CHAR_LENGTH(TRIM(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.type')))) BETWEEN 1 AND 64
        THEN TRIM(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.type')))
        ELSE 'NOTICE'
    END,
    message = JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.message')),
    data_json = CASE
        WHEN COALESCE(JSON_TYPE(JSON_EXTRACT(payload_json, '$.data')), '') = 'OBJECT'
        THEN JSON_EXTRACT(payload_json, '$.data')
    END;
ALTER TABLE modl_player_notifications
    MODIFY COLUMN type VARCHAR(64) NOT NULL,
    MODIFY COLUMN message MEDIUMTEXT NOT NULL,
    DROP COLUMN payload_json;
