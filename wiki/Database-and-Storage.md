# Database and Storage

## Data folder

| Setup | Folder |
|---|---|
| Plugin | `plugins/modl/data/` |
| Jar | `./data/` or `MODL_DATA_DIR` |
| Docker | `/data` in the `modl-data` volume |

| Inside | Holds |
|---|---|
| `database/` | SQLite: `modl.db`, `modl.db-wal`, `modl.db-shm`, `modl.lock` |
| `storage/` | Uploads (evidence, ticket and appeal files, article media, replays, voice clips, and icons) with the hidden `storage/.meta/` |
| `backups/` | Nightly, pre-update, and pre-restore backups ([Backups and Restore](Backups-and-Restore)) |
| `updates/` | Update state and downloaded versions ([Updating](Updating)) |
| `imports/`, `tmp/` | Import files and temporary files |
| `tunnel/` | The program of the [built-in Cloudflare Tunnel](Panel-Port-and-Tunnels#built-in-cloudflare-tunnel) |
| `setup-code.txt` | The setup code while one is needed (with the plugin in `plugins/modl/`) |
| `database-connection.json` | The database chosen in Settings > System > Storage > Database, with its password; readable only by modl's user. `database-connection.superseded.json` is a choice that a configured database replaced |

## SQLite (default)

One modl server at a time can use a database; a second one refuses to start. Do not copy or edit files in `database/` while modl runs; use `backup`. Keep the folder on a local disk. If it is mounted `noexec`, set `embedded.database.sqlite-native-dir` or `MODL_SQLITE_NATIVE_DIR` to a folder that allows native libraries.

## MySQL, MariaDB, PostgreSQL

Tested: MySQL 8.4+, MariaDB 10.11+, PostgreSQL 15+. A move in the panel and `copy-database` refuse an older server; with an older configured database modl starts and prints a warning.

1. Create a database and a user:
   ```sql
   -- MySQL / MariaDB
   CREATE DATABASE modl CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
   CREATE USER 'modl'@'%' IDENTIFIED BY '<password>';
   GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES ON modl.* TO 'modl'@'%';
   ```
   ```sql
   -- PostgreSQL
   CREATE ROLE modl LOGIN PASSWORD '<password>';
   CREATE DATABASE modl;
   \c modl
   CREATE SCHEMA modl AUTHORIZATION modl;
   ALTER ROLE modl IN DATABASE modl SET search_path = modl;
   ```
2. An existing panel moves to it in Settings > System > Storage > Database ([below](#moving-in-the-panel)) or offline with `copy-database` ([Moving and Removing](Moving-and-Removing#to-another-database)). Otherwise set the URL, user, and password: `embedded.database` in `connection.yml`, or `MODL_DATABASE_URL`, `MODL_DATABASE_USERNAME`, `MODL_DATABASE_PASSWORD`.
   ```text
   jdbc:mysql://db.example.com:3306/modl?sslMode=VERIFY_IDENTITY
   jdbc:mariadb://db.example.com:3306/modl?sslMode=verify-full
   jdbc:postgresql://db.example.com:5432/modl?sslmode=verify-full
   ```
3. Start modl. It creates and upgrades its tables itself.

Rules:
- Never put credentials in the URL; modl refuses to start.
- Do not add `useAffectedRows=true`.
- Do not add `sessionVariables` or `options`; modl sets its own session settings. On PostgreSQL choose the schema with `currentSchema` or the role's `search_path`.
- Use TLS to a database on another machine.
- Connect directly or through a session-mode pooler, not a transaction-mode pooler.
- modl's tables, indexes, and migration history (`modl_schema_history`) start with `modl_`; other tables in the database are left alone.
- modl writes no nightly backups for external databases; schedule `backup` or your database's own tools.

Set these on the database server; modl warns at start about each of these that is off:

| Database | Required |
|---|---|
| MySQL, MariaDB | `innodb_flush_log_at_trx_commit=1`; `sync_binlog=1` when the binary log is on |
| PostgreSQL | `fsync=on`, `full_page_writes=on` |

modl sets strict SQL mode (`STRICT_ALL_TABLES`) and `synchronous_commit=on` on its own connections, and WAL with `synchronous` 2 on SQLite, so the server defaults for these do not matter.

### Moving in the panel

In Settings > System > Storage > Database the owner picks SQLite, MySQL, MariaDB, or PostgreSQL, enters host, port, database, user, and password (TLS verifies the server certificate), presses Test connection, then Move database.

- Test connects, checks the server version and the privileges above (with temporary `modl_probe_*` tables it drops again), takes the database's lock, and lists the durability settings that are off, and that a move off SQLite ends the nightly backups. It refuses the current database, one another modl server uses, and one that holds another panel's data. A database that holds an older copy of this panel (the one you moved away from, or an interrupted move) is replaced.
- The move pauses all changes, copies every row, compares the row count of every table in the target, then restarts onto it:

  | Install | Restart |
  |---|---|
  | Plugin (built-in panel) | the plugin restarts the built-in panel |
  | Jar | restarts itself |
  | Docker image | exits; the container's restart policy starts it on the new database (the compose file sets `restart: unless-stopped`; without a policy, start the container again) |
  | Anything else | asks you to confirm that you restart modl yourself, prints `Restart modl to finish the move` and stays paused until you restart |

- While paused, changes answer 503 `DATABASE_MOVING` with `Retry-After`, players cannot join (they are told modl is moving its data) and nobody can sign in; reading works. Imports, storage moves, and Update now cannot start (409 `IMPORT_DATABASE_MOVING`, `STORAGE_DATABASE_MOVING`, `UPDATE_DATABASE_MOVING`), and a move cannot start while one of them runs.
- If anything fails before the restart, the pause ends and modl keeps the current database; press Move database again. If the new database does not answer within 90 seconds of the first start, or another modl server still holds it after 130 seconds (long enough for the lock of a crashed server to expire), modl returns to the previous one and says so; it also returns when the new database no longer holds the copy it made. The previous database is never deleted. modl marks it as moved, so it stops receiving changes and refuses to start on it later (`MODL_DATABASE_REOPEN` with the move id from that refusal overrides it). To go back, move back in the panel, which replaces the old copy and its mark.
- `embedded.database` or `MODL_DATABASE_URL` win over the choice, and the panel then offers no move; modl then renames `database-connection.json` to `database-connection.superseded.json`, so removing them later starts on SQLite.

## Uploads

Local by default, in `storage/`. Settings > System > Storage shows the space used by replays, voice clips, evidence, ticket and appeal files, article media, icons, and other files (refreshed every minute) against the total limit or, on local storage, the free disk. Limits are set there too (or `MODL_MAX_UPLOAD_MB`, `MODL_MAX_STORAGE_GB`, `MODL_MAX_VISITOR_GB`): 100 MB per file, no total limit, and 10 GB for all files from visitors by default; set a total limit on hosts with a disk quota. Articles take at most 50 MB per file, icons and replays 10 MB, voice clips 8 MB. Files from visitors (tickets, appeals) are limited to 64 MB per file and 64 MB per network every 6 hours (neighboring IPv6 networks also share a wider limit), and to 512 MB for all visitors together in that time, and a visitor can add at most 25 files to a ticket or appeal after sending it. When the space for files from visitors is full, the total limit is reached, or the disk is low, they can still write, but not attach files, and required file fields become optional; staff uploads, evidence, replays, and voice clips are not affected. An evidence upload link grants 20 uploads per 30 minutes, and a staff member can have at most 25 unfinished uploads, together up to 5 times the file limit. Writes stop when the disk would drop below 1 GB or 5% free.

Tickets, appeals, and evidence take these file types:

| Files | Endings |
|---|---|
| Images | `.png`, `.jpg`, `.jpeg`, `.jfif`, `.gif`, `.apng`, `.webp` |
| Videos | `.mp4`, `.webm`, `.mov`, `.mkv` |
| Audio | `.mp3`, `.ogg`, `.wav`, `.m4a` |
| Documents and text | `.pdf`, `.txt`, `.log`, `.md`, `.json`, `.yml`, `.yaml` |
| Archives | `.zip` |

Articles take the images, `.txt`, `.log`, and `.md`. Visitors can only attach files they uploaded to that ticket or appeal; links belong in the message.

### S3-compatible storage

In Settings > System > Storage, the owner enters, tests, and saves the S3 connection, then chooses Move uploads to S3. Or set `MODL_STORAGE=s3` and the `MODL_S3_*` variables ([Configuration](Configuration)); the connection and the move are then locked in the panel.

- A move copies and checks every file in the background. Files stay available from the old place until it finishes; new uploads go to the new place at once. While the new place does not answer, files still in the old place are served from there, and the others answer 503 `STORAGE_UNAVAILABLE` until it answers again. It finishes once every upload started before the move has landed or expired, at least one minute after the switch. A file that fails is tried once more after 5 seconds. The copy stops when a storage still cannot be reached after that, or when 3 files in a row fail; it then shows the cause, and the page offers Retry the copy and Move uploads back.
- The old place keeps its copies: they are never served, deletes still reach them, and the owner removes them with Remove old copies. After changing the access keys of a bucket that holds old copies, save the new keys on the same page; deletes and Remove old copies then use them. After 4 old places, remove them before the next move. An old place whose bucket was deleted counts as empty, so Remove old copies forgets it.
- File links point at the panel (`/v1/storage/objects/...`), which serves local files and redirects to the bucket for S3, so links keep working after a move and after Remove old copies.
- Browsers follow that redirect without keys, so the bucket (or the public URL set in front of it, in the panel or with `MODL_S3_PUBLIC_URL`) must allow anonymous reads (`s3:GetObject`) of `modl_instance/*` with explicit Deny statements for `modl_instance/replays/*` and `modl_instance/voice/*`. Without that policy the connection test still passes, but icons, evidence, attachments, and article images do not load.
- With `MODL_STORAGE` set, files left in the storage chosen in the panel stay readable; the console says how to move them.
- Files uploaded while `MODL_STORAGE` is set stay in that storage and are not copied when the variable is removed: modl returns to the storage chosen in the panel, where those files are missing, and their links answer 404. To keep them after removing `MODL_STORAGE=s3`, save the same bucket in the panel and choose Move uploads to S3, which shows them again and copies the other files into it.
- The provider must support conditional writes (`If-None-Match: *`); AWS S3, MinIO, and Cloudflare R2 do.
- The keys need to put, get, delete, and list objects and read the versioning state (`s3:GetBucketVersioning`); on a versioned bucket also `s3:ListBucketVersions` and `s3:DeleteObjectVersion`, or deleted files stay behind as old versions. The connection test fails as access denied without them.
- Browsers and servers upload straight to the bucket, so its CORS rules must allow `PUT` from the panel's origin with the headers `Content-Type` and `If-None-Match`.
- The panel reads PDFs and text files from the bucket to show them, so the CORS rules of the bucket (or of the public URL set in front of it) must also allow `GET` from the panel's origin. Without it these files can only be downloaded.
- Use one bucket per modl installation; keys start with `modl_instance`. modl marks the bucket (`modl_instance/.modl-instance`) and refuses one that another installation uses: the panel refuses to switch to it, and with `MODL_STORAGE` set modl does not start. The secret key is write-only.
- Never make `modl_instance/replays/` or `modl_instance/voice/` public-read, and never grant anonymous reads of the whole bucket. Replays and voice clips are served only through the panel and share links, and modl never builds a storage URL for them.
- Turn on server-side encryption for the bucket (for example SSE-S3 or SSE-KMS on AWS); voice clips are recordings of players.

## Retention

| Data | Default | Set in |
|---|---|---|
| Chat and command logs | 30 days (1 to 3650) | Settings > System > Storage > Retention |
| Audit log | 365 days (30 to 3650) | Settings > System > Storage > Retention |
| Replays | 10 days (1 to 365, or until deleted); an upload that never finished or was refused is removed after a day, also while something below holds it | Settings > System > Storage > Retention |
| Voice clips | 10 days (1 to 365), unfinished and refused uploads as for replays; a clip that something below still needs is reduced to the reported player's track | Settings > System > Storage > Retention |
| Voice activity logs | 7 days (1 to 90) | Settings > System > Storage > Retention |
| Files on tickets and appeals, and evidence files | 90 days (1 to 365, or forever) after the ticket or appeal was closed and the punishment ended | Settings > System > Storage > Retention |
| Player IP addresses | 365 days after last seen (1 to 3650) | Settings > System > Storage > Retention, or `MODL_IP_HISTORY_DAYS` |
| Undelivered player notifications | 90 days after creation (1 to 3650) | Settings > System > Storage > Retention, or `MODL_NOTIFICATION_EXPIRY_DAYS` |
| IP lookup results | refreshed after 30 days; at most 100,000 addresses, never longer than IP history | fixed |
| Uploads never submitted, and knowledgebase images and files no article uses any more | 24 hours | `MODL_STORAGE_UNATTACHED_UPLOAD_TTL` |
| Unfinished tickets (forms opened in game and never sent) | 30 days after the last change | fixed |

Deletion runs every hour (undelivered notifications every minute), and a shorter period also removes existing data older than it. Replays attached to an open ticket, or to the ticket of a punishment in force or not started, are kept until both end, and replays with an open share link until the link is revoked or expires. Voice clips follow the same holds, plus the owner's Keep clip ([Voice Chat](Voice-Chat#retention)). Files on a ticket or appeal, and evidence files, are kept while anything that uses them is open, in force, or not started: the ticket or appeal, a punishment they are evidence for or that names them in its reason or notes, a punishment linked to the ticket, or the punishment an appeal is about. A permanent punishment keeps them until it is pardoned. Linking a file again on the same ticket or punishment starts its 90 days again. A file linked in the knowledgebase, on a homepage card, in a player note, or in a setting such as a quick reply stays as long as that link does. The 90 days never start before the file was stored, so files from an import get the full time. Only the files go: tickets, replies, and punishments stay, and show that the file no longer exists. Links to other websites are not touched. After a restore, these files and replays from before it are not deleted for 14 days. Chat reports keep their own copy of the messages. Imported IP history kept by an import's "keep" choice stays until a live login from that address or a later import with "standard" ([Importing](Importing)).
