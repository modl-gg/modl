INSERT INTO modl_ticket_notes (ticket_id, seq, body, created_at)
SELECT modl_tickets.id, COALESCE(MAX(modl_ticket_notes.seq), 0) + 1, CONCAT('Replay: ', MAX(modl_tickets.replay_url)), MAX(modl_tickets.created_at)
FROM modl_tickets LEFT JOIN modl_ticket_notes ON modl_ticket_notes.ticket_id = modl_tickets.id
WHERE TRIM(modl_tickets.replay_url) <> ''
GROUP BY modl_tickets.id;
ALTER TABLE modl_tickets DROP COLUMN replay_url;
