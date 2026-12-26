ALTER TABLE modl_staff DROP COLUMN ticket_subscription_settings_json;
ALTER TABLE modl_staff ADD COLUMN minecraft_link_confirmed BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE modl_staff SET minecraft_link_confirmed = TRUE WHERE assigned_minecraft_uuid IS NOT NULL;
ALTER TABLE modl_invitations ADD COLUMN invited_by_id VARCHAR(36) COLLATE "C";
