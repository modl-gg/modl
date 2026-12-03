ALTER TABLE modl_players ADD COLUMN session_server_name VARCHAR(64) COLLATE "C";
CREATE INDEX modl_idx_players_session_server ON modl_players (is_online, session_server_name);
