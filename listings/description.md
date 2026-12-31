# modl: support and moderation, self-hosted

Punishments, reports, tickets, appeals, alt detection, replays, and AI chat review, managed from a web panel that runs inside your own server.

modl is a complete moderation and support system for Minecraft servers. It is free, open source under AGPL-3.0, and entirely yours: the panel runs inside your server or proxy (or on its own with Docker), stores everything in your own database, and needs no account or outside service. Your players and staff only ever see your server's name, logo, and domain.

It runs on **Paper, Folia, Spigot, Velocity, and BungeeCord**, from 1.8.8 to the latest release, and on **Fabric**, **NeoForge**, and **Forge** dedicated servers as a server-side mod (Fabric 1.20.1 to 26.4, NeoForge 1.21.1 to 26.4, Forge 1.20.1). The mods have no replays; menus on Fabric need a PacketEvents build for its Minecraft version ([Fabric](https://github.com/modl-gg/modl/wiki/Fabric)), and NeoForge and Forge have no menus. The panel needs Java 21, so servers on 1.8 to 1.16 use a panel on their proxy or on a separate host.

[Source code](https://github.com/modl-gg/modl) | [Documentation](https://github.com/modl-gg/modl/wiki) | [Downloads](https://github.com/modl-gg/modl/releases) | [Discord](https://modl.gg/discord) | [Locale file](https://github.com/modl-gg/modl/blob/main/minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/en_US.yml) | [Config file](https://github.com/modl-gg/modl/blob/main/minecraft/core/src/main/resources/config.yml)

![Player windows in the panel](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-player.png)

## Getting started

1. Put [PacketEvents](https://modrinth.com/plugin/packetevents) and the modl jar in `plugins/` and start the server. On Fabric, NeoForge, or Forge, put the modl mod jar for your loader in `mods/` instead (with [Fabric API](https://modrinth.com/mod/fabric-api) on Fabric).
2. Open the setup address printed in the console and follow the setup wizard.
3. On a network, install modl on the proxy; the proxy's backend servers are listed in the panel with a one-click key for each.

No free port on your host? With your domain on Cloudflare, the built-in Cloudflare Tunnel publishes the panel without opening one.

## Features

### Punishment system

Built to sanction players fairly and consistently while keeping moderator discretion.

- A customizable **point system** that marks players as low, medium, or habitual offenders, separately for gameplay and social offenses
- Customizable durations for every **severity** (lenient, regular, severe) and **offender level**
- Name and skin punishments that **pardon themselves** when the player changes their name or skin
- **Stat-wiping** bans that run a command on your server when they expire (not when pardoned)
- Change durations and pardon (removing the points) without leaving the page
- **Evidence** uploads and links (YouTube, Imgur, and others) on every punishment
- 8-character punishment IDs for appeals, with an appeal form per punishment type, and a code from the game that stops fake appeals
- Bans on offline players start counting down at their next login
- Several bans or mutes run **one after another**, each starting when the previous one ends
- Classic manual punishments too: ban, tempban, mute, tempmute, kick, and blacklist

![Punishing a player from the in-game menu](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-punish-menu.gif)

![Accepting a chat report and punishing from the ticket](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-punish.png)

### Reports and tickets

- In-game `/report`, `/chatreport`, and `/hackreport` that attach the **chat log**, a **replay**, or a **voice clip** of the reported player
- Ticket forms for support, staff applications, bug reports, and anything else you define
- Labels, assignees, quick replies, internal staff notes, and Discord webhooks
- A public page where players follow their ticket or appeal, with email updates when mail is set up

![Reporting a player from the in-game menu](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-report-menu.gif)

![A chat report with its chat log](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-ticket.png)

![A player's appeal on the public page](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/public-appeal.png)

### Replays

- Record a player on request or with a report, then watch it in a **3D viewer in the browser**
- Open the replay from the report, then punish from the same ticket

![Watching a replay in the panel](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/replay-duel.webp)

### Voice chat

- Chat mutes also mute players in **Simple Voice Chat** and **Plasmo Voice**, on one server or a whole network, and each punishment type covers chat, voice, or both
- Reports can save a **voice clip** of what the reporter heard, played in the browser with one lane per speaker
- Clips transcribed by the provider you pick or by a server on your own network
- Players are told before anything is recorded, clips expire on their own, and a player's voice data can be exported or deleted

Voice clips and transcription are off until you turn them on.

### Live moderation

- **Chat rules** that block, warn, or flag a message before it is delivered: word lists, patterns, spam, links, and IP addresses
- Optional screening by a moderation service or your own model, and AI review of what it flags
- Findings land on tickets for staff to apply or dismiss, and an outcome can mute on its own only after your staff has decided at least 50 of its findings and almost always agreed
- Voice chat checked as it is spoken, for watched players or everyone

Live moderation is off until you turn it on.

### AI moderation

- Chat and voice reports reviewed by the AI provider you choose (OpenAI, Anthropic, Google Gemini, or any OpenAI-compatible endpoint), with your own key
- Automatic action only within the limits you set, with hourly and daily budgets, and no offender points until staff confirm it

### Alt detection

- Accounts linked through shared addresses, with optional VPN and proxy lookups from the provider you pick
- Alt-blocking bans that follow a player to their linked accounts

![Inspecting a player in game](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-inspect-menu.gif)

### Staff tools in game

- Staff mode with vanish, freeze, target, and inspection menus, working across a whole network
- Staff chat, slow mode, chat and command logs, and network-wide chat interception
- Punish, inspect, history, notes, and alts menus, plus `/standing` for players

![The in-game staff menu](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-staff-menu.gif)

### The panel

- Dashboard, player profiles with full history, audit log, and analytics
- Roles with fine-grained permissions, staff invitations, two-factor authentication, and passkeys
- Sign in with an emailed code, a password, a passkey, or a one-time link from in game
- A public homepage and knowledgebase with your theme, fonts, and custom CSS
- Available in 11 languages

![The panel dashboard](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-dashboard.png)

![Punishment analytics](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-analytics.png)

![The public homepage players see](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/public-homepage.png)

### Built for self-hosting

- One jar: the panel starts inside your server or proxy, with a setup wizard
- SQLite out of the box, or MySQL, MariaDB, or PostgreSQL, movable from the panel
- Local file storage or any S3-compatible bucket
- Nightly backups, signed releases, and one-click updates with automatic rollback
- Import your history from **LiteBans, AdvancedBan, LibertyBans, BanManager, BanSystem**, or the vanilla ban lists

## Requirements

- Java 21 and 2 GB of memory on the server or proxy that runs the panel (servers behind a proxy run on any Java their Minecraft version needs)
- [PacketEvents](https://modrinth.com/plugin/packetevents) on every Paper, Folia, and Spigot server
- [Fabric API](https://modrinth.com/mod/fabric-api) on every Fabric server
