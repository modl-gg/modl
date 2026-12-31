# modl

modl is a free, open source moderation and support panel for Minecraft servers. Your staff handle punishments, reports, tickets, and ban appeals in the browser or in game.

It runs inside your own server or proxy, or separately with Docker, and your data stays there.

<p align="center">
  <img src="listings/images/replay-duel.webp" alt="Watching a replay in the panel" width="98%">
  <img src="listings/images/panel-player.png" alt="Player windows in the panel" width="49%">
  <img src="listings/images/panel-punish.png" alt="Accepting a chat report and punishing from the ticket" width="49%">
  <img src="listings/images/game-punish-menu.gif" alt="Punishing a player from the in-game menu" width="49%">
  <img src="listings/images/game-report-menu.gif" alt="Reporting a player from the in-game menu" width="49%">
</p>

## What it does

- Watch replays in your browser, no mods or downloads needed. You can also share one with a link that works without an account.
- When supported anticheats flag a player, modl can start recording. If the flags keep coming, you get a report with the replay.
- Punish from the panel or in game. Repeat offenders get longer punishments dynamically (fully configurable).
- Players can report someone in game, with the chat log or a replay attached.
- Players open tickets and appeal bans on a configurable page with your server's name, icon, and colors. No account needed.
- See which accounts share an IP address, and ban a player's alts along with them.
- Staff mode has vanish, freeze, and inventory checks, and works across your whole network.
- Mutes also work in Simple Voice Chat and Plasmo Voice. A report can include a voice clip of what was said.
- Block spam, links, and banned words before anyone sees them. AI can read chat reports and suggest a punishment.
- Update the panel, plugins, and mods from one page, then restart your servers. Docker and some Windows setups need [a manual step](https://github.com/modl-gg/modl/wiki/Updating).

Replays, anticheat reports, voice clips, chat rules, and AI are off until you turn them on. Banning alts needs an IP lookup provider, also off at first. There are free options for all of it, and AI can run on your own machine.

## Quick start

> Paper, Folia, Spigot, Velocity, and BungeeCord for 1.8.8+. Fabric, NeoForge, and Forge on some versions.

You need a supported server with Java 21 or newer, at least 2 GB of memory, and a second open port for the panel.

1. Put [PacketEvents](https://modrinth.com/plugin/packetevents) and `modl-<version>.jar` from the [releases page](https://github.com/modl-gg/modl/releases) in `plugins/`, then start the server. The first start downloads the panel, so wait for the setup code in the console.
2. The panel uses port 8080. Got a different one from your host? Set `embedded.port` in `plugins/modl/connection.yml` and restart.
3. Open `http://<your server address>:<port>/setup`, then enter the setup code and your email. The code lasts an hour. Restart for a new one.

Put the panel on [a domain with HTTPS](https://github.com/modl-gg/modl/wiki/HTTPS-and-Reverse-Proxy) if people reach it over the internet. With a domain on Cloudflare, the [built-in tunnel](https://github.com/modl-gg/modl/wiki/Panel-Port-and-Tunnels#built-in-cloudflare-tunnel) does it without an open port.

Running something else?

- [Velocity or BungeeCord network](https://github.com/modl-gg/modl/wiki/Proxy-Network)
- [Docker or a standalone jar](https://github.com/modl-gg/modl/wiki/Separate-Panel), also for servers on Minecraft 1.16 or older
- [Fabric](https://github.com/modl-gg/modl/wiki/Fabric), or [NeoForge and Forge](https://github.com/modl-gg/modl/wiki/NeoForge-and-Forge). The mods have no replays or anticheat reports, and in-game menus only work on some Fabric versions.
- Moving from [LiteBans, AdvancedBan, LibertyBans, BanManager, BanSystem, or vanilla bans](https://github.com/modl-gg/modl/wiki/Migrating-from-Other-Plugins), or from [modl.gg](https://github.com/modl-gg/modl/wiki/Importing#from-modlgg)

## Links

- [Wiki](https://github.com/modl-gg/modl/wiki)
- [Supported versions and requirements](https://github.com/modl-gg/modl/wiki/Requirements)
- [Discord](https://discord.com/invite/cbEpQsswhE)
- [Report a bug](https://github.com/modl-gg/modl/issues)
- [Build it yourself](dev/README.md#building-from-source)

## License

[AGPL-3.0](LICENSE)
