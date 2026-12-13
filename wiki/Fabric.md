# Fabric

modl runs on Fabric dedicated servers as a server-side mod. Players join with the vanilla client; nothing is installed on their side.

## Versions

| Minecraft | Mod jar | Java | PacketEvents |
|---|---|---|---|
| 1.20.1 | `modl-fabric-1.20.1-<version>.jar` | 17 (21 for `embedded`) | not available, menus show as text |
| 1.21.1 | `modl-fabric-1.21.1-<version>.jar` | 21 | do not install: PacketEvents 2.14.0 to 2.15.1 stop the server at start, menus show as text |
| 1.21.4 | `modl-fabric-1.21.4-<version>.jar` | 21 | do not install: PacketEvents 2.14.0 to 2.15.1 stop the server at start, menus show as text |
| 1.21.11 | `modl-fabric-1.21.11-<version>.jar` | 21 | optional |
| 26.2 | `modl-fabric-26.2-<version>.jar` | 25 | optional |
| 26.3 | `modl-fabric-26.3-<version>.jar` | 25 | optional |
| 26.4 | `modl-fabric-26.4-<version>.jar` | 25 | do not install: PacketEvents 2.15.1 disconnects every login, menus show as text |

Each jar runs only on its Minecraft version. Fabric Loader 0.20.1 or newer and [Fabric API](https://modrinth.com/mod/fabric-api) for that version are required.

Test targets: every version above with Fabric Loader 0.20.1, standalone; 1.20.1 and 26.4 also with a separate panel and behind Velocity 4.3.1 with FabricProxy-Lite.

## Install

1. Put Fabric API and the modl jar for your Minecraft version in `mods/`. For in-game menus add [PacketEvents](https://modrinth.com/plugin/packetevents) for Fabric 2.15.1 or newer where the table says optional.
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
| Anticheat integrations | Not available (Grim, Vulcan, Intave, and Polar are Bukkit plugins). |
| Menus | Need PacketEvents; without it `/standing`, `/report`, and similar commands answer `GUI menus are not available on this server.` and staff use `-p` or the console. |
| `/reload` | Reloads only data packs. Restart the server to restart modl; `/modl reload` and `/modlserver reload` work as on Paper. |
| `/modlserver` | Needs operator level 2. |
| Command blocks and `/execute as` | modl commands run only for the console, RCON, and a player acting as themselves; command blocks and `/execute as` another player or an entity cannot run them. |
| Imports | `/modl import` offers the vanilla ban lists (`banned-players.json` and `banned-ips.json`); the other sources are Bukkit plugins. |
| Commands, punishments, staff mode, freeze, vanish, chat, and tickets | As on Paper. |

## Files

| Path | Holds |
|---|---|
| `config/modl/connection.yml` | Mode and panel connection ([Configuration](Configuration#connectionyml)) |
| `config/modl/config.yml`, `server-features.yml`, `staff_mode.yml`, `punish_gui.yml`, `report_gui.yml` | As in [Plugin Files](Plugin-Files) |
| `config/modl/data/` | Database, uploads, backups (`embedded`) |
| `config/modl/server/` | The built-in panel and its libraries (`embedded`) |
| `config/modl/setup-code.txt` | Current setup code, until setup is done |

## Updating

Replace the modl jar in `mods/` with the same version as the panel and restart ([Updating](Updating#version-rule)).
