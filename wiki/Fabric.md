# Fabric

modl runs on Fabric dedicated servers as a server-side mod. Players join with the vanilla client; nothing is installed on their side.

## Versions

One jar, `modl-fabric-<version>.jar`, runs on every version below; it carries one adapter per Minecraft version and Fabric Loader picks the one that matches.

| Minecraft | Java | PacketEvents |
|---|---|---|
| 1.20.1 | 17 (21 for `embedded`) | not available, menus show as text |
| 1.21.1 | 21 | do not install: PacketEvents 2.14.0 to 2.15.1 crash at start, so Fabric Loader refuses them; menus show as text |
| 1.21.4 | 21 | do not install: PacketEvents 2.14.0 to 2.15.1 crash at start, so Fabric Loader refuses them; menus show as text |
| 1.21.11 | 21 | optional |
| 26.2 | 25 | optional |
| 26.3 | 25 | optional |
| 26.4 | 25 | do not install: PacketEvents 2.15.1 and older disconnect every login, so Fabric Loader refuses them; menus show as text |

Fabric Loader 0.20.1 or newer and [Fabric API](https://modrinth.com/mod/fabric-api) for your Minecraft version are required. Without Fabric API, or on any other Minecraft version, the server stops at start and Fabric Loader names the problem ([Troubleshooting](Troubleshooting#the-server-does-not-let-players-in)).

Test targets: every version above with Fabric Loader 0.20.1, standalone; the oldest and the newest also with a separate panel and behind Velocity with FabricProxy-Lite.

## Install

1. Put Fabric API and `modl-fabric-<version>.jar` in `mods/`. For in-game menus add [PacketEvents](https://modrinth.com/plugin/packetevents) for Fabric 2.15.1 or newer where the table says optional.
2. Pick the mode in `config/modl/connection.yml` (created on the first start):

   | Mode | Use | Guide |
   |---|---|---|
   | `embedded` (default) | The panel runs inside this server; needs Java 21 and 2 GB of heap | [Single Server](Single-Server) |
   | `remote` | A separately hosted panel | [Separate Panel](Separate-Panel#connect-servers) |
   | `behind-proxy` | Behind a Velocity proxy that runs modl | [Behind Velocity](#behind-velocity) |
3. Start the server. It prints `[modl] modl is running (Fabric).` once it is connected.

Every step in those guides applies with these paths: `config/modl/` instead of `plugins/modl/`, and `mods/` instead of `plugins/`.

## Behind Velocity

1. On Velocity set `player-info-forwarding-mode = "modern"`.
2. On the Fabric server install [FabricProxy-Lite](https://modrinth.com/mod/fabricproxy-lite), put the Velocity forwarding secret in `config/FabricProxy-Lite.toml` (`secret = "..."`), and set `online-mode=false` in `server.properties`.
3. Follow [Proxy Network](Proxy-Network#3-each-backend-server). With FabricProxy-Lite installed, the first start creates `config/modl/connection.yml` with `mode: behind-proxy`.

BungeeCord forwarding is not supported on Fabric.

## Differences from Paper

| Feature | On Fabric |
|---|---|
| Replays | Not available. The server reports replays as not supported, `/replay` answers `Replay recording is not available on this server.`, and reports offer no replay. |
| Voice chat | Mutes and clips work as on Paper. modl reads no server permissions here, so `modl.voice.exempt` does nothing: use Exempt from voice recording in the player window ([Voice Chat](Voice-Chat)). |
| Anticheat integrations | Not available (Grim, Vulcan, Intave, and Polar are Bukkit plugins). |
| Menus | Need PacketEvents; without it `/standing`, `/report`, and similar commands answer `GUI menus are not available on this server.` and staff use `-p` or the console. |
| `/reload` | Reloads only data packs. Restart the server to restart modl; `/modl reload` and `/modlserver reload` work as on Paper. |
| `/modlserver` | `reload` needs operator level 2, from a player, the console, or RCON, as on Paper. |
| Command blocks and `/execute as` | Off unless `command_sources` in `config.yml` allows them, as on Paper ([Commands](Commands#command-blocks-and-execute-as)). Fabric always sees the target of `/execute as`. |
| Imports | `/modl import` offers the vanilla ban lists (`banned-players.json` and `banned-ips.json`); the other sources are Bukkit plugins. |
| Same-named commands | modl's commands replace commands with the same name from other mods; change modl's names in `commands` in `config.yml` to keep both. |
| Commands, punishments, staff mode, freeze, vanish, chat, and tickets | As on Paper. |

## Files

| Path | Holds |
|---|---|
| `config/modl/connection.yml` | Mode and panel connection ([Configuration](Configuration#connectionyml)) |
| `config/modl/lib/` | The mod's libraries, downloaded from Maven Central on the first start and checked against pinned checksums |
| `config/modl/config.yml`, `server-features.yml`, `staff_mode.yml`, `punish_gui.yml`, `report_gui.yml` | As in [Plugin Files](Plugin-Files) |
| `config/modl/data/` | Database, uploads, backups (`embedded`) |
| `config/modl/updates/` | The downloaded update and the previous mod file |
| `config/modl/server/` | The built-in panel and its libraries (`embedded`) |
| `config/modl/setup-code.txt` | Current setup code, until it is used |

## Updating

The mod follows the panel's version by itself and finishes with the next normal stop and start; the file in `mods/` keeps its name ([Updating](Updating)). On Windows, replace the modl jar in `mods/` by hand while the server is stopped.
