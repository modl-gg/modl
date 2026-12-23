# modl

Self-hosted moderation and support panel for Minecraft servers: punishments, reports, tickets, appeals, a knowledgebase, alt detection, and replays. Staff work in a web panel; the modl plugin enforces everything on Paper, Folia, Spigot, Velocity, and BungeeCord, and the modl mods on Fabric, NeoForge, and Forge servers.

Documentation: the [wiki](https://github.com/modl-gg/modl/wiki).

<p align="center">
  <img src="listings/images/panel-replay.webp" alt="Watching a replay in the panel" width="98%">
  <img src="listings/images/panel-player.png" alt="Player windows in the panel" width="49%">
  <img src="listings/images/panel-punish.png" alt="Accepting a chat report and punishing from the ticket" width="49%">
  <img src="listings/images/game-punish-menu.gif" alt="Punishing a player from the in-game menu" width="49%">
  <img src="listings/images/game-report-menu.gif" alt="Reporting a player from the in-game menu" width="49%">
</p>

## Downloads

From the [releases page](https://github.com/modl-gg/modl/releases):

- `modl-<version>.jar`: the plugin. It can run the panel inside your server or proxy.
- `modl-embedded-<version>.zip`: the panel for that plugin. The plugin downloads it on first start; without GitHub access, put it in `plugins/modl/server/` yourself.
- `modl-fabric-<version>.jar`: the mod for Fabric servers, one jar for every supported Minecraft version ([Fabric](https://github.com/modl-gg/modl/wiki/Fabric)).
- `modl-neoforge-<version>.jar` and `modl-forge-<version>.jar`: the mods for NeoForge (one jar for every supported Minecraft version) and Forge 1.20.1 servers ([NeoForge and Forge](https://github.com/modl-gg/modl/wiki/NeoForge-and-Forge)).
- `modl-server-<version>.jar`: the panel as a standalone server.
- `ghcr.io/modl-gg/modl:3.0`: the panel as a Docker image, following the 3.0 patch releases.

## Quick start

Needs Java 21 and 2 GB of heap where the panel runs, and [PacketEvents](https://modrinth.com/plugin/packetevents) on every Paper, Folia, and Spigot server ([Requirements](https://github.com/modl-gg/modl/wiki/Requirements)).

- One server: put PacketEvents and `modl-<version>.jar` in `plugins/`, give the panel its own open port (8080 by default), start the server, and open the `/setup` address from the console ([Single Server](https://github.com/modl-gg/modl/wiki/Single-Server)).
- A network: install the plugin on the proxy, which runs the panel, then give each backend server its own key ([Proxy Network](https://github.com/modl-gg/modl/wiki/Proxy-Network)).
- Docker or a standalone jar: [Separate Panel](https://github.com/modl-gg/modl/wiki/Separate-Panel).
- Fabric, NeoForge, or Forge: put the mod jar in `mods/` ([Fabric](https://github.com/modl-gg/modl/wiki/Fabric), [NeoForge and Forge](https://github.com/modl-gg/modl/wiki/NeoForge-and-Forge)).

## Security

- The instance API key and every "Standalone or proxy" server key are full trust: whoever holds one can act as the console or as any staff member. Keep them on your own servers and regenerate or revoke a leaked key. Servers behind a proxy use their own "Behind a proxy" key, never these.
- Use HTTPS for a panel reached over the internet ([HTTPS and Reverse Proxy](https://github.com/modl-gg/modl/wiki/HTTPS-and-Reverse-Proxy)).
- Run the same MAJOR.MINOR release on the panel and every plugin, and exactly the same version of a release candidate ([Updating](https://github.com/modl-gg/modl/wiki/Updating)). Releases are signed, and a Docker update pins the image digest the signed release names.
- Player IPs leave your server only after the owner picks an IP lookup provider in setup or Panel > Settings > Moderation > Player addresses.
- Upload storage has no total limit by default; on a host with a disk quota, set one in Panel > Settings > System > Storage.

## Building from source

Needs JDK 25 to run Gradle (`gradle/gradle-daemon-jvm.properties`; the Fabric build plugin needs it), JDK 21 (the toolchain, `modl.serverJava` in `gradle.properties`), and JDK 8 (`modl.minecraftJava`, the oldest Java the plugin runs on; `./gradlew build` checks the chat rule engine on it) installed beside it, and Node.js 24 or newer. Gradle finds installed JDKs and does not download one. `-Pmodl.skipMods=true` leaves the Fabric, NeoForge, and Forge mods out of a build; a release needs them.

```bash
npm ci
./gradlew dist
```

This writes `dist/modl-<version>.jar`, `dist/modl-embedded-<version>.zip`, `dist/modl-server-<version>.jar`, `dist/modl-fabric-<version>.jar`, `dist/modl-neoforge-<version>.jar`, and `dist/modl-forge-<version>.jar` for the version in `gradle.properties`. The panel's source code link points to the commit it was built from (`MODL_SOURCE_COMMIT`, else the git HEAD; Docker builds have no git, so pass `--build-arg MODL_SOURCE_COMMIT=<sha>`, or set `MODL_SOURCE_COMMIT` for the compose build). A fork sets `MODL_SOURCE_REPOSITORY` to its repository URL the same way (default `https://github.com/modl-gg/modl`; GitHub Actions builds pass their own repository). A plugin jar you built accepts only the zip from the same build: put it in `plugins/modl/server/` before the first start. Docker image: `docker build -t modl-selfhost .`, or `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build`.

## License

[AGPL-3.0](LICENSE)
