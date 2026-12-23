UPDATE modl_punishments SET issuer_name_lower = translate(issuer_name, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz')
WHERE issuer_name IS NOT NULL AND (issuer_name_lower IS NULL OR issuer_name_lower <> translate(issuer_name, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz'));
UPDATE modl_ticket_replies SET author_name_lower = translate(author_name, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz')
WHERE author_name IS NOT NULL AND (author_name_lower IS NULL OR author_name_lower <> translate(author_name, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz'));
