# Cirrus

Fork of [Simplix-Softworks/Cirrus](https://github.com/Simplix-Softworks/Cirrus). The upstream commit it was forked from is not recorded.

Local changes:

- Velocity and BungeeCord menus use [PacketEvents](https://github.com/retrooper/packetevents) instead of Protocolize. PacketEvents is not bundled; the server must have it.
- No Fabric module.
- Clients 1.8.8 and newer.
- Unused upstream features removed: Mojang lookups, JSON serialization, menu effects, and async open.
- Unused schematic helpers removed: rows, add, copy, center slot, and placeholder items.
- Item glint is an item property, written per client version (glint override from 1.20.5, hidden enchantments before).
- On proxies the menu sound plays at the player's entity (1.14 and newer clients).
- On proxies a player's clicks above 20 a second in a menu are dropped.
- No periodic menu update task, and a menu registers its action handlers once, on its first display.

| Module | Platform |
|---|---|
| `cirrus-api` | platform-independent API |
| `cirrus-common` | shared implementation |
| `cirrus-spigot` | Spigot, Paper, Folia |
| `cirrus-bungeecord` | BungeeCord |
| `cirrus-velocity` | Velocity |

The root build includes it as `:libs:cirrus:cirrus-*` and the platform modules shade it into the plugin. Build alone: `./gradlew -p libs/cirrus build`.

License: AGPL-3.0 as part of modl ([`LICENSE`](../../LICENSE)). Upstream is MIT; its notice is in [`LICENSE-UPSTREAM`](LICENSE-UPSTREAM).
