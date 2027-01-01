# Troubleshooting

Check the console first, then `plugins/modl/server/logs/server.log` (built-in panel), `docker compose logs modl`, or the jar's output. `<...>` parts of the messages below vary.

## The server does not let players in

A server that cannot start modl refuses joins and every modl command except `/modl status`, and repeats every minute:

```log
modl is not running: <reason>
<remedy>
Players cannot join until this is fixed.
```

| Reason contains | Fix |
|---|---|
| `PacketEvents is not installed, but modl needs PacketEvents 2.15.1 or newer` | Install or update PacketEvents and restart. |
| `connection.yml: mode must be one of embedded, remote, behind-proxy`, or another `connection.yml:` line | Fix the named key and restart. |
| `connection.yml is not valid YAML at line <n>, column <n>` | Fix that line and restart. Put a password or key that contains `@`, `%`, `*`, `!`, `#`, or `:` in single quotes. |
| `remote.api-key is empty` | Paste the key ([Separate Panel](Separate-Panel#connect-servers), [Proxy Network](Proxy-Network)). |
| `Port 8080 is already in use, so the built-in panel cannot start` | Free the port or change `embedded.port`. |
| `embedded.port is <n>, the port players join on` | Give the panel a second port, or use a tunnel ([Panel Port and Tunnels](Panel-Port-and-Tunnels)). |
| `embedded.port is <n>, the RCON port of this server` | Give the panel another port, or change `rcon.port` in `server.properties`. |
| `is not allowed to listen on port` | Use a port of 1024 or above. |
| `The built-in panel needs Java 21 or newer` | Update Java, or run the panel apart with `mode: remote`. |
| `The built-in panel could not download modl-embedded-<version>.zip` or `The built-in panel could not download modl-release.json` | Allow outbound HTTPS to `github.com`, or put `modl-embedded-<version>.zip` from the address in the message in `plugins/modl/server/`, or set `embedded.download-url` to a mirror. |
| `The built-in panel could not download <library> from Maven Central` | Allow outbound HTTPS to `repo1.maven.org`; it retries on the next start. |
| `The built-in panel could not save` or `Could not create <file> (<cause>)` | Free disk space or fix the permissions of the folder it names; it retries on the next start. |
| `modl-embedded-<version>.zip does not match this modl plugin jar` | The file is from another release or build, or damaged. Delete it to download it again, or use the file from the same release (for a jar you built, the same build's `dist/`). |
| `The modl release at <url> does not verify` or `does not list the modl-embedded-<version>.zip this plugin jar pins` | The mirror serves another or an altered release. Fix it or put the file in by hand. |
| `The built-in panel made no startup progress for 180 seconds` | Read `server.log`; usually a slow disk or network. Restart. |
| `The built-in panel cannot start: Another process is using <folder>` | Two servers share one `plugins/modl` folder; give each its own. |
| `Restart the Minecraft server to finish or roll back the update` | Restart the Minecraft server. |
| `The built-in panel stopped answering. Restarting it...` | Nothing. modl restarts only the panel, at most 3 times an hour; players cannot join until it is back. If it happens often, give the server more memory or [run the panel separately](Separate-Panel). |
| `The built-in panel stopped answering again after 3 restarts within an hour. Restart the Minecraft server to bring it back.` | Restart the server, read `server.log` for the reason, and give it more memory. |
| `The built-in panel did not start again after it stopped answering (<reason>).` | modl tries again by itself. If it gives up, restart the server. |
| `The built-in panel still has not stopped after 60 seconds. modl leaves it behind.` | The old panel hung, and a new one starts anyway. Restart the server when it suits you to free its memory. |
| `The Cloudflare Tunnel needs the panel's https address` | Set `embedded.public-url` (`MODL_PUBLIC_URL`) to the tunnel's `https://` hostname ([Panel Port and Tunnels](Panel-Port-and-Tunnels#built-in-cloudflare-tunnel)). |
| `The Cloudflare Tunnel needs its token` or `is not a Cloudflare Tunnel token` | Copy only the token after `--token` from the Cloudflare dashboard. |
| `Fabric Loader <version> does not let mods add libraries to the class path` | Run a Fabric Loader version this modl release supports ([Fabric](Fabric#versions)), or update modl. |

Players see `The moderation system on this server is not running`, `is being updated` (version mismatch), `cannot accept players until PacketEvents ... is installed`, or `Connection to panel failed` while the plugin is still connecting or cannot reach the panel. They see `Connection to panel failed` for chat right after `/reload` too: modl holds chat until it knows who is muted, which ends when the panel answers.

A Fabric server stops at start, before modl loads, when Fabric Loader refuses the mod:

| Fabric Loader prints | Fix |
|---|---|
| `Mod 'modl' (modl) <version> requires any version of fabric-api, which is missing!` | Install [Fabric API](https://modrinth.com/mod/fabric-api) for your Minecraft version. |
| `Mod 'modl' (modl) <version> requires version 1.20.1, ... of 'Minecraft' (minecraft), but only the wrong version is present` | Run a Minecraft version from the list ([Fabric](Fabric#versions)). |

A NeoForge or Forge server that stops at start with `Missing or unsupported mandatory dependencies:` and `Mod ID: 'minecraft', Requested by: 'modl', Expected range: '...', Actual version: '<version>'` runs a Minecraft version the mod does not support; run one from the list ([NeoForge and Forge](NeoForge-and-Forge#versions)).

## Connecting to the panel

| Message | Fix |
|---|---|
| `Failed to connect to the modl server at <url>, retrying in <n>s (<cause>)` | Panel down or unreachable from this server; check `remote.url`, firewall, DNS. |
| `Lost the connection to the modl server at <url>; reconnecting.` | The panel stopped answering a running server. Players online stay, new logins are refused until it answers again, and `Connected to the modl server at <url>.` follows once it is back. If it does not, check that the panel runs, then `remote.url`, firewall, and DNS. |
| `The modl server at <url> rejected the API key` | The key was regenerated or revoked, at startup or while running. Paste the current key into `remote.api-key`; modl reads it on its next retry and connects without a restart. New logins are refused until then. |
| `This plugin is modl <a>, but the modl server at <url> runs <b>.` | The server prepares the panel's version by itself; restart it when it says so. If it does not, look at its row in Settings > System > Updates ([Updating](Updating#problems)). A plugin newer than the panel waits for the panel's update. |
| `remote.url <url> sends the API key without encryption to a public address` | Use `https://` ([HTTPS and Reverse Proxy](HTTPS-and-Reverse-Proxy)). |
| `[network] This server has no server key yet` | Create a Behind a proxy key, paste it into `remote.api-key`, and run `/modlserver reload`. Players can join meanwhile. |
| `[network] The modl server rejected the server key; retrying` | The key was revoked or belongs to another panel. Create a new one and paste it into `remote.api-key`; modl reads it on its next retry. Players can join meanwhile. |
| `[network] Another server connected to the modl network as <name> with this server key, so this server was disconnected` | Two servers use the same key. Give every server its own key ([Proxy Network](Proxy-Network)). |
| `[network] This server's key is named <key>, but server-name in server-features.yml is <name>` | The network knows a server by its key's name. Use a key named after this server's name in the proxy config and set `server-name` to the same name. |
| `[network] ... its websocket could not be opened` | Your reverse proxy blocks websocket upgrades on `/v1/realtime/ws`. |
| `[Realtime] No answer from the backend within <n>s; reconnecting` | The panel accepted the live-update connection but did not answer it. Check that a reverse proxy passes websocket traffic on `/v1/realtime/ws`, and read the panel's `server.log`. |
| `[Realtime] The modl server ended live updates (<reason>)` | The panel ended the live-update connection for good (realtime disabled or protocol mismatch). Bans and mutes still sync once a minute; fix the reason and restart the server or proxy. |
| `[network] Staff tools on this server stay off: the modl server ended live updates (<reason>)` | The same on a server behind a proxy: freezes, staff mode, and vanish end there. Fix the reason and restart this server. |
| `[network] Velocity passes a player's commands that come within 50 ms of each other straight to the server, ...` | Set `forward-commands-if-rate-limited = false` in `velocity.toml` ([Proxy Network](Proxy-Network#commands-velocity-does-not-show-modl)). |
| `[server-features] server-name is empty in server-features.yml` | Set it to the server's name in the proxy config. |
| `[server-features] Failed to reload <file>: not valid YAML at line <n>, column <n>` or `Failed to reload <file>: <setting> must be a section` | Fix the file at that place and run `/modlserver reload` again. The previous settings stay active until then. |
| `[config] Failed to reload <file>: not valid YAML at line <n>, column <n>` (`/modl reload` answers `Error reloading: <file>: ...`) | `config.yml`, `punish_gui.yml`, or `report_gui.yml` is broken at that place. Fix it and run `/modl reload` again. The previous settings stay active until then. |
| `[config] Failed to load <file>: not valid YAML at line <n>, column <n>` | The same at startup: the defaults are used for that file until you fix it and run `/modl reload`. |
| `<key> in config.yml must be true or false; using <default>.` | Write `true` or `false`. |
| `<key> in server-features.yml must be <form>; using <value>.` | Give the key the form the line names and run `/modlserver reload`. |
| `<key> in <file> has the wrong form (a section where a text belongs, or the reverse); using the bundled text.` | In your `locale/<locale>.yml`, write a text where the bundled file has a text and a section where it has a section. |
| `[network] /proxycmd is disabled for this server's key` | Allow `/proxycmd` for that key in Settings > General > Minecraft servers. |
| `[network] Refused /<command> from <server> console: this command does not run for another server's console.` | `/modl status` and `/modl import` run only in the proxy's own console; run them there. |
| `<n> warnings/errors, see <file>` | The panel wrote warnings or errors to its own log. Open the file for the details. |
| `This server has a maximum heap of <n> MiB` | Give the server at least 2 GB (`-Xmx2G`). |
| `modl ran out of memory and starts again in 10 seconds` | The full server starts itself again. Give it more memory (`-Xmx2G`). |
| `modl ran out of memory again after 3 restarts within an hour and stops. Give it more memory with -Xmx and start it again.` | Raise `-Xmx` and start it again. |
| `The built-in panel is listening on port <n>`, but the page does not open | The host does not forward that port ([Panel Port and Tunnels](Panel-Port-and-Tunnels)). |
| `This server could not open the panel at <url>` | Same cause, or a tunnel that is down. Networks that cannot reach their own public address show it even when the page works. |
| `This server could not open the panel at <url>. Nothing answers at that address on this machine` | The Panel URL is a local address: start the panel or the proxy in front of it, or fix the Panel URL. |
| `modl <a> is available (this plugin is <b>).` or `modl <a> is available (this server runs <b>).` | An update is out ([Updating](Updating)). |
| `Players are connecting from <kind> addresses, so their real IPs are not being forwarded` | Turn on real-IP forwarding (PROXY protocol) in the tunnel or DDoS protection in front of your server or proxy. |

## Cloudflare Tunnel

| Message | Fix |
|---|---|
| `Cloudflare Tunnel connected: <url>` | Working. |
| `Cloudflare Tunnel is not connected after 1 minute` | A wrong or deleted token, or the host blocks outbound port 7844. Copy the token again or ask the host to allow it; modl keeps retrying. |
| `Cloudflare Tunnel cannot start: cloudflared <version> could not be downloaded from <url>` | Allow outbound HTTPS to `github.com`, or put the file from that URL in the folder the message names. |
| `Cloudflare Tunnel cannot start: cloudflared could not be started from <path>` | The data folder is mounted noexec; ask the host to allow running programs there. |
| `Cloudflare Tunnel cannot start: modl has no cloudflared build for <platform>` | Run cloudflared yourself ([Panel Port and Tunnels](Panel-Port-and-Tunnels#other-tunnels)). |

## Database

A separate panel that refuses to start prints `APPLICATION FAILED TO START` with the message under `Description:`; the built-in panel shows it as the `modl is not running` reason.

| Message | Fix |
|---|---|
| `The disk that holds the modl database is full, so modl cannot save changes` | Free disk space. Writes answer 503 `DATABASE_DISK_FULL` until then. |
| `The data directory does not allow executing native libraries` | Set `MODL_SQLITE_NATIVE_DIR` or `embedded.database.sqlite-native-dir` ([Database and Storage](Database-and-Storage)). |
| `Another process is using <data folder>/database. Give each server its own data directory.` | Another modl server runs on the same data folder. Stop it, or give this one its own `MODL_DATA_DIR`. |
| `modl cannot reach its database (<reason>); waiting up to 150 seconds for it to answer.` | Start the database. modl goes on as soon as it answers. |
| `modl could not reach its database (<reason>). Check that it runs, and check MODL_DATABASE_URL and its user name and password (embedded.database).` | The database did not answer within the wait, or it refused the user name or password. |
| `This is a MariaDB server; choose MariaDB. Change the address in MODL_DATABASE_URL (embedded.database.url).` | Use `jdbc:mariadb://` for MariaDB and `jdbc:mysql://` for MySQL. |
| `<database> <version> is older than <minimum>, which modl is tested with; upgrade the database server.` | modl runs, but upgrade the database. |
| `Another modl server is using this database; waiting up to 150 seconds for it to stop.` | Stop the other server. After a crash the lock expires in about 2 minutes. |
| `Another modl server is using this database. Stop it, or give each server its own database.` | The other server did not stop within the wait. Stop it and start again. |
| `modl lost its database lock and stopped serving to protect your data. Restart the server.` | Restart. Requests answer 503 `DATABASE_UNAVAILABLE` until then. |
| `modl could not reach its database for <n> seconds and stopped serving to protect your data. Restart the server once the database answers.` | The database was away for more than 80 seconds. Check it, then restart modl. Requests answer 503 `DATABASE_UNAVAILABLE` until then. |
| `The stopped modl server still has open database connections and lost its database lock` | Restart the server before another modl server uses this database. |
| `A restore of <backup> stopped before it finished replacing the uploaded files` | Stop modl and run the same restore again, or delete the named file to keep both as they are. |
| `The database setting <name> is <value>; set it to <expected>` | Change it on the database server. |
| `The database session is not in strict SQL mode` | Remove whatever overrides the SQL mode, such as a proxy. |
| `The database is in <mode> journal mode instead of WAL` | Restart modl. |
| `The database file does not return freed space to the disk` | Restore the newest nightly backup with `restore --input`. |
| `MODL_DATABASE_URL (connection.yml embedded.database.url) must not contain a user name or password` | Move them to `MODL_DATABASE_USERNAME` and `MODL_DATABASE_PASSWORD`, or to `embedded.database.username` and `embedded.database.password` in `connection.yml`. |
| `MODL_DATABASE_URL (connection.yml embedded.database.url) must not set useAffectedRows` | Remove `useAffectedRows` from the URL. |
| `modl copied its data to <database>. Restart modl to finish the move; changes are paused until then.` | Restart modl. Changes answer 503 `DATABASE_MOVING` until then. |
| `modl copied its data to <database> and exits now; its container restart policy starts it again on the new database.` | Nothing with the compose file. A container without a restart policy stays stopped: start it again. |
| `Moving the database to <database> stopped: <reason>. modl keeps using <current>.` | Fix the reason, then press Move database again in Settings > System > Storage > Database. `The copy does not hold every row` names the first tables whose counts differ. |
| `modl could not reach <database> (<reason>), so it keeps using <previous>.` | The move did not finish. Fix the connection, then move again. `another modl server is using it` means another server holds that database. |
| `<database> does not hold the copy modl made (<reason>), so modl keeps using <previous>.` | The new database was emptied, restored, or replaced before the restart. Move again. `its modl tables are missing`: the tables were dropped; `it holds no record of this move`: it was restored or copied without the move; `it holds the copy of another move`: it holds the data of a different move. |
| `modl cannot start: this database was moved to <database> at <time>.` | modl moved its data away from this database, which no longer receives changes. Use the database it names, or move back in the panel. To use this old copy anyway, start once with the `MODL_DATABASE_REOPEN=<move id>` the line names, then remove it. |
| `modl cannot start: <database> does not hold the copy modl made, so the next start uses <previous> again.` | Restart modl; it returns to the previous database. Then move again. |
| `modl reopened this database, which was moved to <database> at <time>.` | Expected after `MODL_DATABASE_REOPEN`. Remove the variable. |
| `modl now uses <database>. The previous database was kept unchanged.` | Nothing; the move finished. |
| `Waiting up to <n> seconds for <database> to answer.` | The first start after a move waits for the new database: 90 seconds when it does not answer (start it), 130 seconds while another modl server holds it (after a crash its lock expires in about 2 minutes). |
| `The database is set by MODL_DATABASE_URL or connection.yml, so modl no longer uses the one chosen in the panel` | Expected when you set them. Remove them and move in the panel to choose there again. |
| `<data folder>/database-connection.json is not a valid modl database choice` | Restore the file, or remove it to use SQLite again ([Database and Storage](Database-and-Storage#moving-in-the-panel)). |
| `Restart the Minecraft server to finish moving the database.` | The built-in panel did not start again after a move. Restart the server. |
| `This database was last used by modl <newer>` | Start that version again, or restore an older backup ([Updating](Updating#going-back-after-a-completed-update)). |
| `An update from modl <a> to <b> is unfinished` | Start `<a>` to roll back or `<b>` to finish. |
| `The backup before updating modl from <a> to <b> failed` | Free disk space or fix `backups/`; nothing was changed. |
| `modl <b> has been starting for more than <n> minutes after the update from <a>` | It keeps running. Read the log; the line says how to go back ([Updating](Updating)). |
| `The update to modl <b> cannot be prepared (<reason>). Starting modl <a>; modl tries the update again on the next start.` | The built-in panel could not download or verify the update, or a jar could not read or copy it. Fix the reason (network, mirror, disk) and restart, or for a built-in panel put the file it names into `plugins/modl/server/`. |
| `<file> is damaged (<reason>). modl downloads it again.` | Nothing; a file modl downloaded was incomplete. |
| `modl <b>, installed with Update now, runs in place of this modl <a>.` | Expected after Update now. To return to `<a>`, see [Going back](Updating#going-back-after-a-completed-update). |
| `modl <b> is ready. Restart this server to finish the update.` | Restart the server or proxy with a normal stop, not with `/reload`. |
| `This server now runs modl <b> (before: <a>).` | Nothing; the update is done. |
| `modl <b> cannot be installed on this server: <reason>` | Fix the reason, then press Try again in Settings > System > Updates ([Updating](Updating#problems)). |
| `modl <b> did not start (<reason>). Restart this server to return to modl <a>.` | Restart the server. |
| `modl is not running: modl <b> stopped 3 times before it was ready.` | modl put the old file back. Restart the server, read its console for the reason of the stops, then press Try again. |
| `modl <b> did not start on this server, so modl <a> is back. Reason: <reason>` | Fix the reason, then press Try again or Update now. |
| `The update to modl <b> was cancelled. Restart this server to return to modl <a>.` | Restart the server. |
| `modl <a> was put back on this server, so modl <b> is not installed again until you press Try again in Panel > Settings > System > Updates.` | Your host or someone restored the old file ([Updating](Updating#hosts-that-put-the-old-file-back)). |
| `modl <a> could not be put back: <reason>` | The server stays on the newer version. Fix the reason, or replace the file by hand. |
| `modl could not write <file> (<reason>), so it may lose track of its last update.` | Free disk space and give the server's user write access to `plugins/modl/updates/`. |
| `The installed update cannot run on this plugin` | Replace the plugin or mod file with the version the line names. |
| `The update to modl <b> did not start; returning to modl <a>` | The supervisor rolled back. Read `last-failure.json` and the server log, fix the cause, then update again. |
| `The update from modl <a> to <b> did not finish and may have changed the database, and no pre-update backup exists, so modl cannot return to <a> by itself` | Pre-update backups were off. Fix the cause, then replace this modl with `<b>` (the server jar, the plugin, or the image tag) to finish the update, or restore your own backup, move the `pending.json` the line names away, and start `<a>`. |
| `modl lost the connection to its launcher` | The supervisor process was killed. Start modl again. |
| `The stored <name> settings cannot be read by this version of modl` | Those settings were saved by another modl version or edited by hand. Start the version that saved them, or restore a backup ([Updating](Updating#going-back-after-a-completed-update)); until then they show their defaults and saving them is refused. |

On Velocity 3 with Java 24 or newer, loading SQLite prints four harmless `WARNING:` lines about a restricted method.

## Storage

| Message | Fix |
|---|---|
| `Moving the uploaded files to <kind> storage stopped` | The text in parentheses names the cause, such as `The S3 endpoint could not be reached: Read timed out` (the endpoint is down, blocked, or its name does not resolve). Fix it, then press Retry the copy in Settings > System > Storage. Files stay available meanwhile. |
| `Moved the uploaded files to <kind> storage (...). The old copies were kept` | Remove them in Settings > System > Storage once you no longer need them. |
| `MODL_STORAGE selects <kind> storage, but files uploaded earlier are still in the storage chosen in the panel` | They stay readable. To move them, remove `MODL_STORAGE`, move them in Settings > System > Storage, then set it again. |
| `modl cannot start: the storage set by MODL_STORAGE cannot be used: <reason>.` | The bucket belongs to another modl installation (its `modl_instance/.modl-instance` differs) or holds files without that marker. Give each installation its own bucket; if the files are this installation's, store the text the line names as `modl_instance/.modl-instance`. |
| `This modl installation cannot use the storage for uploaded files: <reason>.` | The ownership marker of the storage uploads go to no longer matches this installation. Fix it as above, or move the uploads to storage of their own in Settings > System > Storage. |
| `modl cannot read the versioning state of the S3 bucket <bucket>` | Allow `s3:GetBucketVersioning` for the modl keys ([Database and Storage](Database-and-Storage)). Until then, deleted files may stay in the bucket as old versions. |
| `Voice clips are being removed early: storage is full (<used> of <limit>).` | The total storage limit is reached, so the oldest voice clips nothing holds are deleted before their period ends. Raise the limit in Settings > System > Storage or shorten the voice clip period in Settings > System > Storage > Retention ([Voice Chat](Voice-Chat#retention)). |

## Sign-in

| Symptom | Fix |
|---|---|
| No email arrives | Without SMTP, codes are in the console. With SMTP, use the test in Settings > General > Email. A ticket or appeal that closes without any staff reply sends no email. |
| `Codes are not sent to <address> for the next <time>` | 200 wrong codes in 24 hours; wait, or sign in another way. |
| Setup code expired or locked | Restart the server that hosts the panel ([First Run](First-Run)). |
| Passkey option missing or failing | Open the panel at its Panel URL, over HTTPS (or `localhost`) on a domain name; a Panel URL that is an IP address, such as `http://127.0.0.1:8080`, has no passkeys. |
| `In-game panel login is disabled because this server does not verify player accounts.` | Offline-mode server or BungeeCord forwarding; see `panel_login.allow_offline_mode`. |
| Wrong links in game or email | Set the panel URL in Settings > General > Panel, or `public-url` / `MODL_PUBLIC_URL`. |

## In game

| Symptom | Fix |
|---|---|
| `You don't have permission to use this command.` | Link the Minecraft account to a staff account and check the role ([Permissions](Permissions)). |
| A player lost the link to their ticket | Staff cannot see or share it. It is in the emails about the ticket, and in the chat message the player gets in game when staff reply. |
| `You must verify your identity before using staff commands. Use /verify` | Staff 2FA is on; run `/verify`. |
| `modl cannot recognize commands typed in this server's console, so ... are refused until modl is updated.` (or `... is refused ...`) | modl does not know how this server or proxy build reads its console, so the console-only commands, and `/modlserver reload` from the console of a Paper server, are refused there. Update modl; until then other modl commands from the console still run as the console, and `/modlserver reload` works in game. |
| `modl cannot recognize sign commands on this server, so players can run modl commands only by typing them until modl is updated.` | modl cannot tell a sign click apart from a typed command on this server build, so modl commands that a sign, another plugin, or `/execute` runs for a player are refused. Update modl. |
| `GUI menus are not available on this server.` | Install PacketEvents on that proxy or Fabric server, or use `-p`. NeoForge and Forge have no menus ([NeoForge and Forge](NeoForge-and-Forge#differences-from-paper)). |
| `Punishment types not loaded.` | The plugin has not reached the panel yet; check the connection lines above. |
| Muted players still chat on a backend server | Install modl on every backend server ([Proxy Network](Proxy-Network#signed-chat-and-mutes)). |
| Muted players still talk in voice chat | Check the voice chat plugin line at start ([Voice Chat](Voice-Chat#console-lines)); on a network, install modl on every backend server ([Proxy Network](Proxy-Network#voice-chat)). |
| `Voice chat integration failed: <plugin> <version> is not supported (<reason>).` | Update modl or the voice chat plugin; voice mutes are not enforced on that server until then. |
| `Plasmo Voice encryption is unavailable; voice evidence is off on this server.` | Update Plasmo Voice; voice mutes still work, but no voice clips are saved on that server until then ([Voice Chat](Voice-Chat#console-lines)). |
| A report offers no Attach Voice | The reporter did not hear the reported player within the buffer window, the reported player is exempt, voice evidence is off, or the reporter already saved 5 voice reports this hour ([Voice Chat](Voice-Chat#reports)). |
| Bans reach online players up to a minute late | `realtime.enabled` is off, or the websocket on `/v1/realtime/ws` is blocked. |
| `[stat-wipe] Failed for <name>; it stays pending without keeping the player out` | The stat-wipe commands did not run: on a proxy no server behind it was connected or one did not confirm the wipe, or a command in `stat-wipe-commands` (`server-features.yml`) is unknown or was refused. The player can join meanwhile. The wipe runs again at their next join after you change `stat-wipe-commands` and run `/modlserver reload`, after a restart, or on a proxy once the connected servers change or its connection to the panel is back. |
| Players hang on "Encrypting..." behind a proxy with LimboAPI | Keep `proxy.packet_interception: auto` (or `disabled`). |
| `Live moderation dropped <n> chat lines in the last minute: the queue is full.` | More chat reaches the panel than live moderation can check; the dropped lines are kept in the chat log but not checked. Give the panel more memory or CPU ([Live Moderation](Live-Moderation#console-lines)). |
| `Live voice moderation fell back to watched players: transcription is behind.` | The local transcription server cannot keep up with every speaker. Use a faster model or machine, raise the live transcriptions at a time, or set Players to Watched players ([Live Moderation](Live-Moderation#live-voice)). |
| Any other live moderation line | [Live Moderation](Live-Moderation#console-lines) |
| `Transcription is paused: <reason>. Reports keep their audio and wait for transcription.` | Fix the reason in Settings > Moderation > Transcription: connect or confirm a provider, raise the report limits, or check the provider's key and status. Reports are analysed once their clips are transcribed ([Transcription](Transcription#reports)). |
| Discord messages do not arrive | Settings > General > Webhooks shows the last failure until a restart. Only Discord webhook URLs are accepted. |
| `proxycheck.io without a key reached its limit of 100 lookups today` | New addresses stay unknown until tomorrow (UTC); save a free key in Settings > Moderation > Player addresses. |
| `Refused the login of <uuid>: its player name does not follow the Minecraft name rule` | The name is not 1 to 16 letters, digits, or underscores (or a Bedrock prefix); fix the name source, such as an offline-mode or Bedrock plugin. |
| `<name> joined without passing modl's login check, so modl disconnected them` | Another plugin allowed a login after the server or a plugin refused it (a whitelist or ban bypass), so modl never checked it; remove that override. |
| `An earlier import's kept IP history is still being released` | A `standard` import is still releasing kept IP history; try again later. |
| `There is not enough free disk space to copy the <source> database` | Free disk space on the server; the copy is deleted after the import. |
| `<source> is running and keeps its database file open` | Remove that plugin's jar (keep its folder), restart, and import again ([Migrating from Other Plugins](Migrating-from-Other-Plugins)). |
| `Uploaded files are being moved to another storage` | Wait for the move in Settings > System > Storage, then import. |
| `modl is moving to another database` | Wait for the move in Settings > System > Storage > Database, then import. |
| `The import from modl.gg is waiting: <reason>. modl keeps trying for up to <n> minutes.` | Free disk space or make the database reachable; the import continues on its own. After that time it pauses; resume it on the import page that the pause line names. |
| `The import from modl.gg paused: <reason>. Open <page> to resume it.` | Fix the reason, then resume it on that page. When the line says to abandon or finish it instead (the archive file is missing or changed), the import cannot resume: abandon it before staff access is restored, or finish it with the imported data after that. |
| `Missing locale: <key>` | A bundled message is missing; report it with the key. Your own `locale/<locale>.yml` cannot cause it. |
| `locale_config.date_format '<pattern>' has <problem>; using MM/dd/yyyy HH:mm.` | Fix the pattern in `config.yml` ([Plugin Files](Plugin-Files#configyml)) and restart. Dates use `MM/dd/yyyy HH:mm` until then. |
| `locale_config.timezone '<zone>' is not a known time zone; using the server time zone.` | Use a zone such as `UTC` or `Europe/London` in `config.yml` and restart. Dates use the server's zone until then. |

Still stuck: open an [issue](https://github.com/modl-gg/modl/issues) with the version, platform, mode, and log lines, without keys or emails. `/modl status` prints a report without them.
