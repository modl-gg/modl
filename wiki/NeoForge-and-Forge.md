# NeoForge and Forge

modl runs on NeoForge and Forge dedicated servers as a server-side mod. Players join with the vanilla client; nothing is installed on their side.

## Versions

| Jar | Minecraft | Java | Loader build, or newer |
|---|---|---|---|
| `modl-neoforge-<version>.jar` | 1.21.1 | 21 | NeoForge 21.1.268 |
| | 1.21.4 | 21 | NeoForge 21.4.161 |
| | 1.21.11 | 21 | NeoForge 21.11.48 |
| | 26.2 | 25 | NeoForge 26.2.0.95 |
| | 26.3 | 25 | NeoForge 26.3.0.119 |
| | 26.4 | 25 | NeoForge 26.4.0.34-beta |
| `modl-forge-<version>.jar` | 1.20.1 | 17 (21 for `embedded`) | Forge 1.20.1-47.4.29 |

The NeoForge jar runs on every NeoForge version above and picks its adapter for the server's Minecraft version. The Forge jar runs only on Forge for Minecraft 1.20.1. On any other Minecraft version the loader stops the server before modl loads, with `Missing or unsupported mandatory dependencies:` and `Mod ID: 'minecraft', Requested by: 'modl', Expected range: '...', Actual version: '<version>'`. An older loader build than the table lists is refused the same way, with the loader's own mod ID. Forge 1.20.1 runs on Java 17, but the built-in panel (`embedded`) needs Java 21: start the server on Java 21, or use `remote` or `behind-proxy` on Java 17.

PacketEvents has no NeoForge or Forge build, so menus show as text ([Differences from Paper](#differences-from-paper)).

Test targets: every version above with its tested build, standalone; with a separate panel and behind Velocity on the oldest and the newest version that supports it.

## Install

1. Put the modl jar for your loader in `mods/`.
2. Pick the mode in `config/modl/connection.yml` (created on the first start):

   | Mode | Use | Guide |
   |---|---|---|
   | `embedded` (default) | The panel runs inside this server; needs Java 21 and 2 GB of heap | [Single Server](Single-Server) |
   | `remote` | A separately hosted panel | [Separate Panel](Separate-Panel#connect-servers) |
   | `behind-proxy` | Behind a Velocity proxy that runs modl | [Behind Velocity](#behind-velocity) |
3. Start the server. It prints `[modl] modl is running (NeoForge).` (or `(Forge).`) once it is connected.

Every step in those guides applies with these paths: `config/modl/` instead of `plugins/modl/`, and `mods/` instead of `plugins/`.

## Behind Velocity

1. On Velocity set `player-info-forwarding-mode = "modern"`.
2. On the server install [Proxy-Compatible-Forge](https://modrinth.com/mod/proxy-compatible-forge) and set the Velocity forwarding secret in `config/proxy-compatible-forge.toml` (`[forwarding]` with `enabled = true`, `mode = "MODERN"`, and `secret = "..."`), then set `online-mode=false` in `server.properties`. On NeoForge 1.21.1 to 1.21.11, [NeoVelocity](https://modrinth.com/mod/neovelocity) works too.
3. Follow [Proxy Network](Proxy-Network#3-each-backend-server). With either mod installed, the first start creates `config/modl/connection.yml` with `mode: behind-proxy`.

NeoForge 26.3 and 26.4 cannot run behind a proxy yet: Proxy-Compatible-Forge 1.3.1 stops them at start, and NeoVelocity has no build for Minecraft 26. Use `embedded` or `remote` there. BungeeCord forwarding is not supported.

## Differences from Paper

| Feature | On NeoForge and Forge |
|---|---|
| Replays | Not available. The server reports replays as not supported, `/replay` answers `Replay recording is not available on this server.`, and reports offer no replay. |
| Voice chat | Mutes, staff captures, and live voice work as on Paper; Attach Voice needs the report menu. modl reads no server permissions here, so `modl.voice.exempt` does nothing: use Exempt from voice recording in the player window ([Voice Chat](Voice-Chat)). |
| Anticheat integrations | Not available (Grim, Vulcan, Intave, and Polar are Bukkit plugins). |
| Menus | Not available: `/standing`, `/report`, and similar commands answer `GUI menus are not available on this server.` and staff use `-p` or the console. |
| `/reload` | Reloads only data packs. Restart the server to restart modl; `/modl reload` and `/modlserver reload` work as on Paper. |
| `/modlserver` | `reload` needs operator level 2, from a player, the console, or RCON, as on Paper. |
| Command blocks and `/execute as` | Off unless `command_sources` in `config.yml` allows them, as on Paper ([Commands](Commands#command-blocks-and-execute-as)). The server always sees the target of `/execute as`. |
| Imports | `/modl import` offers the vanilla ban lists (`banned-players.json` and `banned-ips.json`); the other sources are Bukkit plugins. |
| Same-named commands | modl's commands replace commands with the same name from other mods; change modl's names in `commands` in `config.yml` to keep both. |
| Commands, punishments, staff mode, freeze, vanish, chat, and tickets | As on Paper. |

## Files

| Path | Holds |
|---|---|
| `config/modl/connection.yml` | Mode and panel connection ([Configuration](Configuration#connectionyml)) |
| `config/modl/config.yml`, `server-features.yml`, `staff_mode.yml`, `punish_gui.yml`, `report_gui.yml` | As in [Plugin Files](Plugin-Files) |
| `config/modl/data/` | Database, uploads, backups (`embedded`) |
| `config/modl/updates/` | The downloaded update and the previous mod file |
| `config/modl/server/` | The built-in panel and its libraries (`embedded`) |
| `config/modl/setup-code.txt` | Current setup code, until it is used |

The mod carries its own libraries, so nothing is downloaded for it besides the built-in panel.

## Updating

The mod follows the panel's version by itself and finishes with the next normal stop and start; the file in `mods/` keeps its name ([Updating](Updating)). On Windows, replace the modl jar in `mods/` by hand while the server is stopped.
