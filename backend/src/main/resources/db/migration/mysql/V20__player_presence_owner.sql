UPDATE modl_players SET is_online = FALSE, last_logout_at = last_login_at WHERE is_online = TRUE AND session_server_name IS NULL;
DROP INDEX modl_idx_players_online ON modl_players;
