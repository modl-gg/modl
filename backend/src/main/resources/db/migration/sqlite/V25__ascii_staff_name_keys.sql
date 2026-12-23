UPDATE modl_punishments SET issuer_name_lower = lower(issuer_name)
WHERE issuer_name IS NOT NULL AND (issuer_name_lower IS NULL OR issuer_name_lower <> lower(issuer_name));
UPDATE modl_ticket_replies SET author_name_lower = lower(author_name)
WHERE author_name IS NOT NULL AND (author_name_lower IS NULL OR author_name_lower <> lower(author_name));
