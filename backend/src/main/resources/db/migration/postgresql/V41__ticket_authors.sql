ALTER TABLE modl_ticket_replies ADD COLUMN author_id VARCHAR(64) COLLATE "C";
ALTER TABLE modl_ticket_notes ADD COLUMN issuer_id VARCHAR(64) COLLATE "C";
UPDATE modl_ticket_replies
SET author_id = (SELECT modl_staff.id FROM modl_staff WHERE modl_staff.username_lower = modl_ticket_replies.author_name_lower)
WHERE is_staff = TRUE AND author_name_lower IS NOT NULL;
UPDATE modl_ticket_notes
SET issuer_id = (
    SELECT MIN(modl_staff.id) FROM modl_staff
    WHERE modl_staff.username = modl_ticket_notes.issuer_name OR modl_staff.username_lower = lower(modl_ticket_notes.issuer_name)
    HAVING COUNT(*) = 1
)
WHERE issuer_name IS NOT NULL;
CREATE INDEX modl_idx_ticket_replies_author_id ON modl_ticket_replies (author_id, created_at);
