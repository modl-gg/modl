CREATE TABLE modl_player_notifications_typed (
    player_id VARCHAR(36) NOT NULL,
    id VARCHAR(64) NOT NULL,
    created_at BIGINT NOT NULL,
    type VARCHAR(64) NOT NULL,
    message TEXT NOT NULL,
    data_json TEXT,
    PRIMARY KEY (player_id, id),
    CONSTRAINT modl_fk_player_notifications_player FOREIGN KEY (player_id) REFERENCES modl_players (id) ON DELETE CASCADE
) WITHOUT ROWID;
INSERT INTO modl_player_notifications_typed (player_id, id, created_at, type, message, data_json)
SELECT
    player_id,
    id,
    created_at,
    CASE
        WHEN json_type(payload_json, '$.type') = 'text'
            AND length(trim(json_extract(payload_json, '$.type'))) BETWEEN 1 AND 64
        THEN trim(json_extract(payload_json, '$.type'))
        ELSE 'NOTICE'
    END,
    json_extract(payload_json, '$.message'),
    CASE
        WHEN json_type(payload_json, '$.data') = 'object' THEN json_extract(payload_json, '$.data')
    END
FROM modl_player_notifications
WHERE json_type(payload_json, '$.message') = 'text'
    AND trim(json_extract(payload_json, '$.message')) <> '';
DROP TABLE modl_player_notifications;
ALTER TABLE modl_player_notifications_typed RENAME TO modl_player_notifications;
CREATE INDEX modl_idx_player_notifications_created ON modl_player_notifications (created_at);
