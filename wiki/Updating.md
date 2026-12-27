# Updating

## Version rule

The panel and every plugin must run the same MAJOR.MINOR version (3.0.x with 3.0.y is fine). A release candidate (such as `3.0.0-rc.1`) matches only itself: the panel and every plugin run exactly that version. A plugin that does not match is refused: players cannot join a standalone server or proxy until both match, and a server behind a proxy keeps its staff tools off. A running server that is refused keeps up to 5,000 chat and 5,000 command log entries and sends them once both match. For a new MAJOR.MINOR, update the panel first, then every plugin; to, from, or between release candidates, follow [Release candidates](#release-candidates).

Back up before a MAJOR.MINOR update ([Backups and Restore](Backups-and-Restore)).

## How

| Setup | Patch release (same line) | New MAJOR.MINOR or a release candidate |
|---|---|---|
| Docker | Set `MODL_IMAGE_TAG=<version>@sha256:<digest>` in `.env` (shown in Settings > System > Updates and in the console), then `docker compose pull && docker compose up -d` | same |
| Docker built from source | `git pull`, then `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build` | same |
| Jar | Settings > System > Updates > Update now, or `java -jar modl-server.jar update` | same, or replace the jar and restart |
| Built-in panel (plugin) | Settings > System > Updates > Update now | Replace the plugin jar on every server and restart; the new jar downloads its own `modl-embedded-<version>.zip` (or takes it from `plugins/modl/server/`). Update now is refused. |
| Plugin or mod on any server | Replace `modl-<version>.jar` (on Fabric, NeoForge, and Forge the modl jar in `mods/`) and restart | same |

- Update now on a built-in panel restarts only the panel; players cannot join for a few seconds and online players stay. If the console asks for it, restart the Minecraft server to finish or roll back.
- `java -jar modl-server.jar update` downloads and verifies the release; start modl as usual to finish. Flags: `--check`, `--version <v>`, `--prerelease`, `--acknowledge-plugin-update` (needed for another MAJOR.MINOR or a release candidate).
- `java -jar modl-server.jar` always starts a small supervisor that runs the server as a second JVM with the same Java options, so updates and rollbacks work on every start. Only the server JVM loads modl, but `-Xms` is reserved by both: count it twice, or leave `-Xms` out. Options that open a port (a monitoring agent, a debugger, JMX) go into the environment variable `MODL_SERVER_JAVA_OPTIONS`, which only the server JVM gets; `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, and `_JAVA_OPTIONS` are not passed on. The Docker image runs one JVM.
- Release candidates (versions such as `3.0.0-rc.2`) are offered only with Settings > System > Updates > Include pre-releases on (Super Admin), or with `--prerelease` on the `update` command; Docker shows the `MODL_IMAGE_TAG` line to set.
- The Docker digest is the one the signed release names, so a moved tag cannot change what you run.
- Releases are signed. Only a release signed with a key built into your modl installs; a build without keys shows no updates, and you replace files by hand. A release can withdraw a release key only when it is also signed with modl's offline recovery key, and a recovery key only when another recovery key signed it, so a stolen signing key cannot withdraw the recovery key, not even through a record an older modl version wrote. A withdrawn key stops new updates signed with it; a version that is already installed keeps starting.
- Update checks: a conditional check of the signed release file about every 12 hours, identified only by `User-Agent: modl/<version>`. Turn them off in Settings > System > Updates or with `MODL_UPDATE_CHECK=false`.

## Release candidates

Moving to, from, or between release candidates (for example `3.0.0-rc.1` to `3.0.0-rc.2` or `3.0.0`) changes the exact version every side must run:

1. Stop every Minecraft server that runs modl.
2. Update the panel: Docker sets `MODL_IMAGE_TAG=<version>@sha256:<digest>` and runs `docker compose pull && docker compose up -d`; a jar uses Update now or the `update` command with `--acknowledge-plugin-update` (`3.0.0-rc.1` cannot install a newer version by itself: replace its jar by hand); a built-in panel is updated by the plugin jar in step 3.
3. Replace `modl-<version>.jar` on every server with the same version, update PacketEvents to the version in [Requirements](Requirements), then start them again.

While you run a release candidate in Docker, keep `MODL_IMAGE_TAG` pinned to it: the default `3.0` tag follows the newest release, so `docker compose pull` without the pin moves the panel away from your plugins.

## What happens on the first start of a new version

1. modl backs up the database to `backups/pre-update-<...>.zip` (keeps 3). `MODL_PRE_UPDATE_BACKUP=false` skips it.
2. It upgrades the database schema. The panel answers 503 `UPDATE_STARTING` until the start completes.
3. If the new version fails to start, or stops making progress for 15 minutes (180 seconds for the built-in panel; a long backup, restore, or migration gets more time), an update installed with Update now or the `update` command returns to the previous version and restores that backup by itself; after a stall, the built-in panel does so when the Minecraft server restarts. A jar you replaced by hand, Docker, and other unsupervised starts keep running and print once how to go back. After a manual update that has not finished (`updates/pending.json` exists), starting the previous version restores the pre-update backup by itself.
4. Without a pre-update backup, a supervised start that may have changed the database cannot go back by itself. After 3 failed starts, or one that stopped making progress, it stops trying, records the failure in `last-failure.json`, and refuses to start until you replace this modl with the new version (the server jar, the plugin, or the image tag), or restore your own backup, move `updates/pending.json` away, and start the previous version.

A failed pre-update backup aborts the update and keeps the old data; free disk space or fix `backups/`.

## Going back after a completed update

A database used by a newer version refuses an older one. Either start the newer version again, or restore a backup made by the older version into an empty database with the older version's `restore` ([Backups and Restore](Backups-and-Restore)). `MODL_ALLOW_DOWNGRADE=true` lets an older version start when the schema did not change.

After Update now, an older jar or plugin starts the newer version again and runs `restore` with it, and prints:

```log
modl <b>, installed with Update now, runs in place of this modl <a>. To go back to <a>, stop modl and move <file> away.
```

1. Stop modl and move `data/updates/committed.json` away.
2. When the update changed the schema, restore the backup with the older version.
3. Start the older version.

Files in `data/updates/`: `pending.json` (an update in progress), `committed.json`, `last-failure.json`, `revoked-keys.json` (release keys a recovery-signed release withdrew, with the keys that withdrew them), `state.lock`, `versions/` (downloaded releases), and `run/` (verified copies in use). A built-in panel that cannot download a staged update (no network, a mirror that is down), and a jar that cannot read or copy one (a full or read-only disk), start the current version and try again on the next start.

## When Update now is not offered

| Reason in Settings > System > Updates | What to do |
|---|---|
| Plugin below the version the release needs | Replace the plugin jar with the version it names first |
| The release has no download for this installation | Download it from the release page and install it by hand |
| Signed with a release key this installation does not know | Download it from the release page and install it by hand; later releases are offered again |
| Needs a newer installer | Download it from the release page and install it by hand |
| Needs Java <n> | Update Java, then update modl |
| Install an earlier version first | Install the version it names, start it once, then update |
