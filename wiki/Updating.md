# Updating

## Version rule

The panel and every plugin or mod must run the same MAJOR.MINOR version (3.0.x with 3.0.y is fine). A release candidate (such as `3.1.0-rc.1`) matches only itself. A server that does not match is refused: players cannot join a standalone server or proxy until both match, and a server behind a proxy keeps its staff tools off. A running server that is refused keeps up to 5,000 chat and 5,000 command log entries and sends them once both match.

Servers follow the panel by themselves: each one downloads the plugin or mod of the panel's version, checks it, and finishes with its next restart. The version 3.0.0-rc.1 cannot do this; see [From 3.0.0-rc.1](#release-candidates).

Back up before a MAJOR.MINOR update ([Backups and Restore](Backups-and-Restore)).

## Update

| Panel | Patch release (3.0.0 to 3.0.1) | New MAJOR.MINOR (3.0.1 to 3.1.0), or to, from, or between release candidates |
|---|---|---|
| Built into the plugin or mod | Settings > System > Updates > Update now. The panel restarts by itself; players cannot join for a few seconds and online players stay. Then restart each server when it suits you. | Update now. Nothing changes until every server has the new version ready; then restart them. The panel changes when its own server or proxy restarts. |
| Jar | Update now. The panel restarts by itself. Then restart each server when it suits you. | Update now. Once every server is ready, restart them. The panel changes by itself when the first standalone server or proxy comes back on the new version. |
| Docker | Set the `MODL_IMAGE_TAG=<version>@sha256:<digest>` line from Settings > System > Updates in `.env`, then `docker compose pull && docker compose up -d`. Then restart each server when it suits you. | Same line and commands. Players cannot join until the standalone server or proxy shows Restart to finish and is restarted. |
| Docker built from source | `git pull`, then `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build` | Same, but install the plugin and mod files of your own build on every server by hand. |

- Restart the server or proxy that runs the panel first, or with a separate panel all standalone servers and proxies together: the panel changes with the first one and refuses the others until they restart too. Servers behind a proxy restart in any order; one that restarts earlier keeps its staff tools off until the panel runs the new version.
- Stop servers normally. Velocity, BungeeCord, Fabric, NeoForge, and Forge replace the file while they stop, so a killed server starts on the old version, and its next normal restart finishes the update.
- `/reload` does not finish an update. Restart the server.
- A server that was off during the update catches up when it starts, and needs one more restart.
- The modl file keeps its name, so `modl-3.0.0.jar` can hold a newer version. `/modl status` prints the version that runs.
- Settings > System > Updates > Install patch updates automatically (off by default) installs patch releases one hour after the backup hour, never a new MAJOR.MINOR. It needs a built-in panel or the jar. The servers still finish with their next restart.
- If the console asks for it after Update now, restart the Minecraft server to finish or roll back.

With a jar, `java -jar modl-server.jar update` also downloads and verifies the release; start modl as usual to finish. Flags: `--check`, `--version <v>`, `--prerelease`. The servers follow only once the panel runs the new version. With a new MAJOR.MINOR players cannot join in between, so the command only says so and prints the line with `--version <v>` that goes ahead.

## Servers on the Updates page

| Settings > System > Updates shows | What to do |
|---|---|
| Downloading | Wait. |
| Ready | Wait until the other servers are ready too. |
| Restart to finish | Restart this server. |
| Waiting | Wait; the server has not reported on this update yet. |
| Not connected | Start the server, or press Continue without them. It catches up at its next start. |
| Another version than the panel, or Unknown status | Read the server's console. A 3.0.0-rc.1 server is replaced by hand. |
| Up to date | Nothing. |

| Button | Effect |
|---|---|
| Continue without them | Works once the panel has its own download. The other servers may restart into the new version, and the panel no longer waits for the ones left out. They are refused once the panel runs it, until they run it too. If a proxy is left out, no player can join until it is updated. |
| Cancel update | Possible until the panel runs the new version. A server that already runs it returns to the old version with its next restart. |
| Try again | Servers with a problem download and check the version again. |

### Problems

Fix the cause, then press Try again. Replacing the modl file by hand with the panel's version always works too.

| Problem | What to do |
|---|---|
| Updates are turned off in its config.yml | Set `update_checker.enabled` and `update_checker.install` to `true` and restart, or replace the file by hand. |
| Runs a build without release keys | You built this file yourself. Replace it by hand. |
| The download failed | Allow outbound HTTPS to `github.com`, or set a [mirror](#servers-without-github-access). |
| The download did not match the signed release | The mirror or a proxy serves an altered or another file. Fix it. |
| Needs an earlier modl version first | Install the version the console names by hand, start it once, then try again. |
| Needs Java, PacketEvents, Fabric Loader, NeoForge, or Forge `<version>` | Update that, restart, then try again ([Requirements](Requirements)). |
| Its requirements cannot be checked | Compare the server with [Requirements](Requirements), then replace the file by hand. |
| modl `<version>` does not support this server | Run a supported Minecraft version ([Requirements](Requirements)). |
| Not enough free disk space | Free disk space on the server. |
| The modl file cannot be written | Give the server's user write access to the modl file and its folder. |
| The modl file was not found | Put the modl file directly in `plugins/` (`mods/` for a mod) and restart. |
| The modl file was changed | It was replaced while the server ran, or another modl file waits in the update folder. Restart. |
| The modl file is a link | Put a real file in its place, or replace the file the link points to by hand. |
| There is more than one modl file | Delete the one you do not use. |
| Windows locks the modl file, replace it by hand | Proxies and mods on Windows cannot replace their own file. Stop the server, replace it, and start again. |
| The update folder is turned off in bukkit.yml | Set `settings.update-folder` to `update` and restart, or replace the file by hand. |
| The old modl file was put back | See [Hosts that put the old file back](#hosts-that-put-the-old-file-back). |
| modl `<version>` did not start | The server returned to the old version. Read its console for the reason. |
| modl `<version>` was withdrawn | The update was cancelled. Press Update now to start it again. |
| Cannot be updated | The server's console names the reason, such as another running server that uses the same `plugins/modl` folder. Give every server its own. |

### Hosts that put the old file back

Some hosts install a fixed modl file at every start. modl then stops trying and prints that the old version was put back. Turn that installer off or set it to the new version in the host's panel, then press Try again.

### Keep a server from updating

Set `update_checker.install: false` in its `config.yml` (create the file on a server behind a proxy) and restart. It still counts as a server of the update, so a new MAJOR.MINOR waits until you press Continue without them. Replace its file by hand.

### Servers without GitHub access

Every server downloads its own file, from GitHub unless you set a mirror. Set `embedded.download-url` in the server's `connection.yml`, in every mode, or `MODL_UPDATE_BASE_URL` in its environment. The mirror needs the GitHub layout with every file of the release you use:

| Path | Used by |
|---|---|
| `latest/download/modl-release.json` | Update checks of the panel |
| `download/v<version>/modl-release.json` | Everything |
| `download/v<version>/modl-<version>.jar` | Paper, Folia, Spigot, Velocity, BungeeCord |
| `download/v<version>/modl-fabric-<version>.jar`, `modl-neoforge-<version>.jar`, `modl-forge-<version>.jar` | Mods |
| `download/v<version>/modl-embedded-<version>.zip` | Built-in panel |
| `download/v<version>/modl-server-<version>.jar` | Jar |

## By hand

For a server that cannot update itself, a build without release keys, or [3.0.0-rc.1](#release-candidates):

1. Stop the server.
2. Replace the modl file in `plugins/` (`mods/` on Fabric, NeoForge, and Forge) and leave no second one.
3. Start the server. A new built-in panel downloads its own `modl-embedded-<version>.zip`, or takes it from `plugins/modl/server/`.

For a new MAJOR.MINOR, update a separate panel first, then the servers.

## Release candidates

Release candidates are offered only with Settings > System > Updates > Include pre-releases on (Super Admin), or with `--prerelease` on the `update` command.

3.0.0-rc.1 cannot install a newer version by itself, not the panel and not the servers:

1. Stop every Minecraft server that runs modl.
2. Update a separate panel: Docker sets `MODL_IMAGE_TAG=<version>@sha256:<digest>` and runs `docker compose pull && docker compose up -d`; a jar is replaced by hand.
3. Replace the modl file on every server, update PacketEvents to the version in [Requirements](Requirements), then start them again.

While you run a release candidate in Docker, keep `MODL_IMAGE_TAG` pinned to it: the default `3.0` tag follows the newest release, so `docker compose pull` without the pin moves the panel away from your servers.

## Releases, checks, and the jar

- Releases are signed. Only a release signed with a key built into your modl installs; a build without keys shows no updates, and you replace files by hand. A release can withdraw a release key only when it is also signed with modl's offline recovery key, and a recovery key only when another recovery key signed it, so a stolen signing key cannot withdraw the recovery key, not even through a record an older modl version wrote. A withdrawn key stops new updates signed with it; a version that is already installed keeps starting.
- The Docker digest is the one the signed release names, so a moved tag cannot change what you run.
- Update checks: a conditional check of the signed release file about every 12 hours, identified only by `User-Agent: modl/<version>`. Turn them off in Settings > System > Updates or with `MODL_UPDATE_CHECK=false`.
- `java -jar modl-server.jar` always starts a small supervisor that runs the server as a second JVM with the same Java options, so updates and rollbacks work on every start. Only the server JVM loads modl, but `-Xms` is reserved by both: count it twice, or leave `-Xms` out. Options that open a port (a monitoring agent, a debugger, JMX) go into the environment variable `MODL_SERVER_JAVA_OPTIONS`, which only the server JVM gets; `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, and `_JAVA_OPTIONS` are not passed on. The Docker image runs one JVM.

## What happens on the first start of a new version

1. modl backs up the database to `backups/pre-update-<...>.zip` (keeps 3). `MODL_PRE_UPDATE_BACKUP=false` skips it.
2. It upgrades the database schema. The panel answers 503 `UPDATE_STARTING` until the start completes.
3. If the new version fails to start, or stops making progress for 15 minutes (180 seconds for the built-in panel; a long backup, restore, or migration gets more time), an update installed with Update now or the `update` command returns to the previous version and restores that backup by itself; after a stall, the built-in panel does so when the Minecraft server restarts. A jar you replaced by hand, Docker, and other unsupervised starts keep running and print once how to go back. After a manual update that has not finished (`updates/pending.json` exists), starting the previous version restores the pre-update backup by itself.
4. A plugin or mod that does not start keeps players out until the next restart, which brings back the previous file; a built-in panel gets its database from before the update back too. That version is not installed again until you press Try again or Update now. If the new file cannot be loaded at all, put the old one back by hand.
5. Without a pre-update backup, a supervised start that may have changed the database cannot go back by itself. After 3 failed starts, or one that stopped making progress, it stops trying, records the failure in `last-failure.json`, and refuses to start until you replace this modl with the new version (the server jar, the plugin, or the image tag), or restore your own backup, move `updates/pending.json` away, and start the previous version.

A failed pre-update backup aborts the update and keeps the old data; free disk space or fix `backups/`.

## Going back after a completed update

A database used by a newer version refuses an older one. Either start the newer version again, or restore a backup made by the older version into an empty database with the older version's `restore` ([Backups and Restore](Backups-and-Restore)). `MODL_ALLOW_DOWNGRADE=true` lets an older version start when the schema did not change.

First turn off Settings > System > Updates > Install patch updates automatically, or modl installs the patch again.

After Update now, an older jar or plugin starts the newer version again and runs `restore` with it, and prints:

```log
modl <b>, installed with Update now, runs in place of this modl <a>. To go back to <a>, stop modl and move <file> away.
```

1. Stop modl and move `data/updates/committed.json` away.
2. When the update changed the schema, restore the backup with the older version.
3. Start the older version. A server whose modl file you replace with the version before its last update keeps it until you press Try again.

Files in `data/updates/`: `pending.json` (an update in progress), `committed.json`, `last-failure.json`, `revoked-keys.json` (release keys a recovery-signed release withdrew, with the keys that withdrew them), `state.lock`, `versions/` (downloaded releases), and `run/` (verified copies in use). A built-in panel that cannot download a staged update (no network, a mirror that is down), and a jar that cannot read or copy one (a full or read-only disk), start the current version and try again on the next start.

## When Update now is not offered

| Reason in Settings > System > Updates | What to do |
|---|---|
| Plugin below the version the release needs | Replace the plugin or mod file with the version it names first |
| The release has no download for this installation | Download it from the release page and install it by hand |
| Signed with a release key this installation does not know | Download it from the release page and install it by hand; later releases are offered again |
| Needs a newer installer | Download it from the release page and install it by hand |
| Needs Java <n> | Update Java, then update modl |
| Install an earlier version first | Install the version it names, start it once, then update |
