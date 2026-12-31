DROP INDEX modl_idx_storage_files_origin_created ON modl_storage_files;
CREATE INDEX modl_idx_storage_files_origin_created ON modl_storage_files (origin, created_at, size_bytes);
CREATE INDEX modl_idx_storage_files_created ON modl_storage_files (created_at, storage_key);

CREATE TABLE modl_ticket_files (
    ticket_id VARCHAR(64) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    attached_at BIGINT NOT NULL,
    PRIMARY KEY (ticket_id, storage_key),
    CONSTRAINT modl_fk_ticket_files_ticket FOREIGN KEY (ticket_id) REFERENCES modl_tickets (id) ON DELETE CASCADE,
    CONSTRAINT modl_fk_ticket_files_file FOREIGN KEY (storage_key) REFERENCES modl_storage_files (storage_key) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_ticket_files_file ON modl_ticket_files (storage_key);

CREATE TABLE modl_punishment_files (
    punishment_id VARCHAR(64) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    attached_at BIGINT NOT NULL,
    PRIMARY KEY (punishment_id, storage_key),
    CONSTRAINT modl_fk_punishment_files_punishment FOREIGN KEY (punishment_id) REFERENCES modl_punishments (id) ON DELETE CASCADE,
    CONSTRAINT modl_fk_punishment_files_file FOREIGN KEY (storage_key) REFERENCES modl_storage_files (storage_key) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX modl_idx_punishment_files_file ON modl_punishment_files (storage_key);
