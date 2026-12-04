ALTER TABLE modl_tickets ADD COLUMN closed_at BIGINT;
UPDATE modl_tickets SET closed_at = updated_at WHERE status = 'closed';
CREATE INDEX modl_idx_tickets_closed ON modl_tickets (closed_at);
