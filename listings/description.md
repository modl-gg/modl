# modl: moderation and support reimagined

modl is a free, open source moderation and support panel for Minecraft servers. Your staff handle punishments, reports, tickets, and ban appeals in the browser or in game.

It runs inside your own server or proxy, or separately with Docker, and your data stays there.

Works on Paper, Folia, Spigot, Velocity, and BungeeCord for 1.8.8+, and as a mod on some Fabric, NeoForge, and Forge versions. The mods have no replays or anticheat reports, and in-game menus only work on some Fabric versions. Check the [supported versions](https://github.com/modl-gg/modl/wiki/Requirements) first.

[Wiki](https://github.com/modl-gg/modl/wiki) | [Downloads](https://github.com/modl-gg/modl/releases) | [Discord](https://discord.com/invite/cbEpQsswhE) | [Source code](https://github.com/modl-gg/modl)

![Player windows in the panel](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-player.png)

## Getting started

1. Put [PacketEvents](https://modrinth.com/plugin/packetevents) and the modl jar in `plugins/`, then start the server. On Fabric, NeoForge, or Forge, the modl mod goes in `mods/`.
2. Open the setup address from the console and enter the setup code.
3. On a network, install modl on the proxy first. The panel then lists your other servers and makes a key for each one.

No free port on your host? With a domain on Cloudflare, the [built-in tunnel](https://github.com/modl-gg/modl/wiki/Panel-Port-and-Tunnels#built-in-cloudflare-tunnel) works without one.

## Features

### Punishments

- Punish from the panel or in game. Repeat offenders get longer punishments dynamically (fully configurable).
- Points mark players as medium or habitual offenders, separately for gameplay and social offenses.
- Bans for a bad name or skin lift themselves once the player changes it.
- Add screenshots, videos, and links as evidence.
- Every punishment has a short ID the player can appeal with.
- Prefer it simple? Ban, tempban, mute, kick, and blacklist work too.

![Punishing a player from the in-game menu](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-punish-menu.gif)

![Accepting a chat report and punishing from the ticket](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-punish.png)

![Setting the lengths of a punishment type](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-punishment-type.png)

### Reports, tickets, and appeals

- Players can report someone in game, with the chat log or a replay automatically attached.
- Configure your own forms for support, staff applications, bug reports, or anything else.
- Players open tickets and appeal bans on a configurable page with your server's name, icon, and colors. No account needed.
- Staff get labels, assignees, quick replies, and private notes. New tickets can go to your Discord.

![Reporting a player from the in-game menu](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-report-menu.gif)

![A chat report with its chat log](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-ticket.png)

![A player's appeal on the public page](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/public-appeal.png)

### Replays

- Watch **replays in your browser**, no mods or downloads needed.
- Share one with a link that works without an account.
- When supported anticheats flag a player, modl can start recording. If the flags keep coming, you get a report with the replay.

Replays and anticheat reports are off until you turn them on.

![Watching a replay in the panel](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/replay-duel.webp)

### Auto moderation

- Block spam, links, IP addresses, and banned words before they show up in chat. Or let the message through and warn the player.
- AI can read chat reports and suggest a punishment. Pick a provider like OpenAI, Anthropic, Gemini, and more. Or run a local model yourself.
- It can check normal chat too, for things a word list misses. What it finds goes on a ticket for your staff.
- AI **auto moderation** is available with a flip of a toggle. Very accurate (tested with Gemini Flash-Lite models). Fully configurable.
- A punishment from AI doesn't make the next one longer until your staff confirm it.

All of this is off until you turn it on. Many free and locally hosted options are available, and chat only goes to an outside service if you connect one.

![An AutoMod ticket with its suggestion](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-automod.png)

### Voice chat

- Mutes also work in Simple Voice Chat and Plasmo Voice. Pick chat, voice, or both for each punishment type.
- A report can include a voice clip of what was said. Staff play it in the browser and can listen to one speaker at a time.
- Turn clips into text with an AI provider you pick, or on your own machine.
- With that set up, modl can also listen **live** for rule breaking and open a ticket with the clip.

Voice mutes work right away. The rest is off until you turn it on, and players see a message in chat before they're recorded.

![A voice clip with its transcript](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-voice.png)

### Alt accounts

- See which accounts share an IP address.
- Ban a player's alts along with them.
- Spot VPNs and proxies with a lookup provider you pick (free ones available). Banning alts needs one too.

![Inspecting a player in game](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-inspect-menu.gif)

![The linked accounts of a player](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-accounts.png)

### Staff tools in game

- Staff mode has vanish, freeze, and inventory checks, and works across your whole network.
- Staff chat, slow mode, and chat and command logs.
- In-game menus for punishments, history, notes, and alts. Players check their own record with `/standing`.

![The in-game staff menu](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/game-staff-menu.gif)

### The web panel

- 150+ hours of human effort went into fine-tuning every workflow and component in here, no vibeslop UI.
- Player profiles, audit log, analytics, tickets, and more.
- Roles & permissions that decide exactly what each staff member can do.
- Sign in with an email code, a password, a passkey, or a link from in-game.
- A public homepage and knowledgebase with your colors, fonts, and custom CSS.
- 11 languages.

![The panel dashboard](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-dashboard.png)

![Punishment analytics](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/panel-analytics.png)

![The public homepage players see](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/public-homepage.png)

![The homepage with and without your own theme](https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/public-theme.png)

### Running it

- Works with SQLite out of the box. MySQL, MariaDB, and PostgreSQL work too, and you can switch from the panel.
- Keep files on your own disk or in S3-compatible storage.
- With SQLite, your database is backed up every night.
- Update the panel, plugins, and mods from one page, then restart your servers. Docker and some Windows setups need [a manual step](https://github.com/modl-gg/modl/wiki/Updating).
- **Bring your history from [LiteBans, AdvancedBan, LibertyBans, BanManager, BanSystem, or the vanilla ban lists](https://github.com/modl-gg/modl/wiki/Migrating-from-Other-Plugins).**
