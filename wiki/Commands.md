# Commands

Commands run on the server that runs the modl core: a standalone server, or the proxy of a network. Servers behind a proxy only have `/modlserver` and `/proxycmd`.

- Permissions are panel role permissions ([Permissions](Permissions)), not Bukkit or LuckPerms nodes. Staff get them by linking their Minecraft account ([First Run](First-Run#link-your-minecraft-account)).
- "staff" below means a linked staff member. With `staff_2fa.enabled`, staff commands also need a confirmed `/verify`.
- The console and RCON run everything except player-only commands, with no permission check; only the local console runs the [console only](#console-only) commands. Command blocks and `/execute as` are off by default ([below](#command-blocks-and-execute-as)).
- Tab completion lists every modl command to every player, because roles are checked when a command runs. Argument suggestions, such as player names, appear only for commands you can run and match what you have typed.
- A missing, unknown, or invalid argument, or extra input after the last one, is answered by modl in the `locale` of `config.yml`; a missing argument names the usage, and a mistyped subcommand lists the closest matches.
- Aliases are set under `commands:` in `config.yml` ([Plugin Files](Plugin-Files#configyml)).
- `<required>`, `[optional]`.

## Players

| Command | Aliases | Arguments | Does |
|---|---|---|---|
| `/report` | | `<player>` | Report menu for an online player (needs menus) |
| `/chatreport` | `cr` | `<player>` | Report with the player's recent chat attached |
| `/hackreport` | `hr` | `<player> [details]` | Cheating report, with a replay when recording is on |
| `/apply` | | | Staff application ticket |
| `/bugreport` | | | Bug report ticket |
| `/support` | | | Support ticket |
| `/tclaim` | `claimticket` | `<ticket id> <key>` | Link a ticket made on the website to your account |
| `/standing` | | | Your standing and punishments (menu) |
| `/iammuted` | | `<player>` | Tell an online player you are muted (only while muted, every 5 minutes) |
| `/modl` | | | Version |
| `/modl help` | | `[page]` | Commands you can use |
| `/modl link` | | `<code>` | Link your Minecraft account to your panel account |
| `/modl panel` | | | One-time panel sign-in link for linked staff; refused on offline-mode servers unless `panel_login.allow_offline_mode` |

Ticket commands have a 60 second cooldown per ticket type (`/report` and `/hackreport` share one). `/standing` has a 60 second cooldown too.

## From report to punishment

https://github.com/user-attachments/assets/624395db-d5af-4c94-8408-900165f51c13

1. In game: `/report <player>`, pick a reason, and confirm. Cheating reasons offer a replay capture while the reported player is being recorded ([Replays](Replays)); chat reasons can attach the player's recent chat.
2. Panel > Tickets: open the new report.
3. View replay opens the replay over the ticket (Esc closes it).
4. Pick the quick reply Accept, then choose the punishment type and severity. One button punishes the player, sends the reply, and closes the ticket.

## Staff

| Command | Aliases | Arguments | Permission |
|---|---|---|---|
| `/staffmenu` | | | staff (players only, needs menus) |
| `/inspect` | `ins`, `check`, `lookup`, `i` | `<player or punishment id> [-p]` | view players |
| `/history` | `hist` | `<player> [-p [page]]` | view players |
| `/notes` | | `<player> [-p [page]]` | view players |
| `/alts` | `alt` | `<player> [-p [page]]` | view players |
| `/reports` | | `[player] [-p [page]]` | `ticket.view.all`; with a player also view players |
| `/punish` | `p` | `<player> [type] [reason] [flags]` | `punishment.apply.<ordinal>` of the type |
| `/ban` | | `<player> [duration] [reason] [flags]` | `punishment.apply.2` |
| `/mute` | | `<player> [duration] [reason] [flags]` | `punishment.apply.1` |
| `/kick` | | `<player> [reason]` | `punishment.apply.0` |
| `/blacklist` | | `<player> [reason] [flags]` | `punishment.apply.5` |
| `/warn` | | `<player> <reason> [-s]` | `player.warn` |
| `/pardon` | | `<player or punishment id> [reason]` | `punishment.modify.pardon` |
| `/unban` | | `<player or punishment id> [reason]` | `punishment.modify.pardon` |
| `/unmute` | | `<player or punishment id> [reason]` | `punishment.modify.pardon` |
| `/staffchat` | `sc` | `[message]` | staff |
| `/localchat` | `lc` | `[message]` | staff (players only) |
| `/chat` | | | staff (shows help) |
| `/chat staff` | | | staff (players only, staff chat enabled) |
| `/chat toggle` | | | `staff.chat.toggle` |
| `/chat clear` | | `[lines]` (at most 500) | `staff.chat.clear` |
| `/chat slow` | | `<seconds\|off>` | `staff.chat.slow` |
| `/stafflist` | | `[-p [page]]` | staff |
| `/staffmode` | `modmode`, `sm`, `mm` | | `staff.modactions` (players only) |
| `/vanish` | `v` | | `staff.modactions` (players only) |
| `/freeze` | | `<player>` | `staff.modactions` |
| `/target` | | `[player]` | `staff.modactions` (players only) |
| `/replay status` | | `[player]` | `staff.modactions` |
| `/replay record` | | `<player>` | `staff.modactions` |
| `/replay stop` | | `<player>` | `staff.modactions` |
| `/replay capture` | | `[player]` | `staff.modactions` |
| `/chatlogs` | | `<player> [page]` | `staff.chatlogs` |
| `/commandlogs` | | `<player> [page]` | `staff.commandlogs` |
| `/watchplayer` | | `<player> <hours> <reason>` | `voice.watch` ([Live Moderation](Live-Moderation#watch-list)) |
| `/voiceclip status` | | `<player>` | `voice.capture` and view players |
| `/voiceclip capture` | | `<player> <reason>` | `voice.capture` and view players (players only; [Voice Chat](Voice-Chat#staff-captures)) |
| `/voiceclip attach` | | `<ticket> <player> <reason>` | `voice.capture` and view players ([Voice Chat](Voice-Chat#staff-captures)) |
| `/interceptnetworkchat` | `inc` | | `staff.intercept` (players only) |
| `/verify` | | | staff, players only; with `staff_2fa.enabled` |
| `/modl reload` | | | owner (Super Admin) or console; also Reload modl in the staff menu's settings |

View players: `punishment.view`, `punishment.modify`, or any `punishment.apply.<ordinal>`.

`-p` (or `print`) prints to chat instead of opening a menu. Consoles, and servers and proxies without menus, always print. `/reports` without a player lists the open reports. `/punish` with no type opens the punishment menu.

`/inspect` with an 8-character uppercase punishment id (`/inspect QPGGDOOF`, as `/history` lists it, without the `#`) prints that punishment; when no punishment has that id, it inspects the player of that name.

`/pardon` ends every active or not-yet-started punishment of the player; `/unban` and `/unmute` only bans or mutes. An 8-character uppercase punishment id targets that punishment.

`/warn <player> <reason>` adds a warning to the player's notes and shows it to the player once: at once when they are online, else when they next join (kept for the undelivered notification period, 90 days by default, Settings > System > Storage > Retention). A player who joins sees their newest 5 waiting warnings and how many older ones there are. Each staff member can write 20 notes and warnings a minute, in the game and the panel together; the console has no limit. Change both numbers under Advanced in Settings > Staff > Roles.

`/freeze <player>` freezes an online player or unfreezes a frozen one. A frozen player cannot move, run commands, hurt players or mobs (arrows and other projectiles included), or chat with anyone but staff. A freeze stays when the player disconnects (staff see `<player> logged out while frozen.`) and applies again when they join, until staff unfreeze them, also while they are offline. Freezes are kept in the memory of the server that runs the core (the proxy on a network), so restarting it releases every freeze; servers behind a proxy release them within about 2 minutes after the proxy is back. At most 4,096 players are frozen at once.

`/staffchat` without a message switches staff chat mode on or off; `/localchat` without a message switches it off. `/staffchat <message>` from the console is sent as `Console`, and the console shows the line too, also when no staff member is online. `/localchat <message>` sends one message as normal chat while staff chat mode stays on: shown as `<your in-game name> message` to the players on your server only, with the checks of normal chat (a mute or freeze stops it), and recorded in chat logs.

Staff chat mode and `/interceptnetworkchat` last for one session: they start off every time you join (moving between servers of a network keeps them), so leaving the network, or a restart of the server that runs the core (the proxy on a network), turns both off. After a rejoin, switch staff chat mode on again before chatting.

Vanished staff are hidden from players outside staff mode, with no join or leave message, also when they move to another server of the network. Advancements of vanished staff and staff in staff mode are not announced on Paper, Folia, Fabric, NeoForge, and Forge. Death messages are hidden when the victim or the killer is vanished (`staff_mode.hide_vanished_deaths` in `config.yml`). Minecraft's own `/msg`, and name completion for `/tell` on 1.8, still find vanished players. In staff mode, a container a vanished staff member opens and a target's inventory open as read-only copies: items cannot be taken out or put in.

## Console only

In the console of the server that runs the core, not through RCON, command blocks, `/execute as`, or `/proxycmd`. Only a command typed in the console counts, not one another plugin or mod runs as the console on its own. Exceptions on Paper, Folia, Spigot, BungeeCord, Fabric, NeoForge, and Forge: a command that a plugin or mod runs as the console while it handles the line you typed (a console macro or alias) counts, and so does a data pack function you start with `/function` in the console; functions started any other way (ticks, schedules, advancements) never count. On Velocity only the line you typed counts: a command another plugin runs as the console while it handles that line is refused. On a server build where modl cannot recognize the console input, these are refused and the console says so at startup ([Troubleshooting](Troubleshooting#in-game)).

| Command | Does |
|---|---|
| `/modl import` | Usage and the sources found here |
| `/modl import <source>` | Preview an import from another plugin (required before confirm) |
| `/modl import <source> confirm <widen\|skip> <keep\|standard>` | Start it ([Migrating from Other Plugins](Migrating-from-Other-Plugins)) |
| `/modl import status` | Progress or last result |
| `/modl import cancel` | Stop it |
| `/modl status` | Support report without keys or emails, also while modl is not running (Settings > System > Status shows the same) |

## Command blocks and /execute as

Paper, Folia, Spigot, Fabric, NeoForge, and Forge. Set in `config.yml` under `command_sources` and applied by `/modl reload` ([Plugin Files](Plugin-Files#configyml)); a refused source is told which key to set. Proxies have neither.

| Runs a modl command | Runs as | Allowed |
|---|---|---|
| A player, also through a click in a book or lectern, or a function run for a player (such as an advancement reward) | that player | always |
| The console or RCON | the console | always |
| A data pack function (`load`, `tick`, `/schedule`) | the console, but not for the console only commands | always |
| Another plugin or mod running a command as the console, such as an anticheat issuing a ban | the console, but not for the console only commands | always |
| A command block or command block minecart | the console | `command_blocks: true` |
| `/execute as <player> run ...`, where modl sees the target (below) | that player, with their staff role and `/verify` state | `execute_as: true`, from a command block also `command_blocks: true` |
| `/execute as` an entity that is not a player | | never |
| A sign click command, another plugin's sender, or anything else | | never |

`/execute at`, `positioned`, and `as` yourself do not count as running as another player. `/modl link`, `/modl panel`, `/verify`, and `/tclaim` run only for the player who typed them.

With `execute_as: true`, anyone who can use `/execute` (operators, and command blocks when `command_blocks` is on) can act as any online player, staff included: ban as a moderator, read staff chat, or open their menus.

modl sees the target of `/execute as` on Fabric, NeoForge, and Forge, and on 1.8 to 1.12 from every sender, and on Paper and Folia 1.13 and newer only in a command block. Elsewhere Bukkit hands modl the sender that started `/execute`, so `execute_as` has no effect there and the command runs as that sender, never with more power. A command block minecart, and a command block on Spigot 1.13 and newer, therefore run as a command block. A Paper build where modl cannot read a command block's target refuses command blocks and, while `command_blocks` is on, says so in the console.

## Minecraft servers

| Command | Who | Does |
|---|---|---|
| `/modlserver reload` | A player with Bukkit permission `modl.server.reload` (op; operator level 2 on Fabric, NeoForge, and Forge), the console, or RCON; never command blocks, functions, or other plugins or mods | Reload `server-features.yml` and `staff_mode.yml`; behind a proxy also the `remote` settings of `connection.yml` and the `locale` messages |
| `/proxycmd <command>` | console or RCON of a server behind a proxy, or another plugin or mod running it as the console | Run a modl command on the proxy, if its key allows it; commands for the proxy's own console are refused |

## Punishment arguments

| Flag | On | Meaning |
|---|---|---|
| `-s`, `-silent` | `/ban`, `/mute`, `/kick`, `/blacklist`, `/punish`, `/warn` | No public announcement (staff are still notified); on `/warn`, no staff notice |
| `-public` | `/ban`, `/mute`, `/kick`, `/blacklist`, `/punish` | Announce this punishment even when it is silent by default ([Permissions](Permissions#punishment-types)). With `-s` too, it stays silent |
| `-ab`, `-alt-blocking` | `/ban`, `/blacklist`, `/punish` | Also blocks alt accounts; `/punish` refuses it if the type does not allow it |
| `-sw`, `-stat-wipe` | `/ban`, `/blacklist`, `/punish` | Wipe stats when it ends; `/punish` refuses it if the type does not allow it |
| `-lenient`, `-regular` (`-normal`), `-severe`, `-severity <level>` | `/punish` | Severity, default regular. Levels: `low`, `lenient`, `regular`, `normal`, `severe`, `aggravated`. Refused on single-severity and until-change types. The offense level comes from the player's history. |

- `/ban` and `/mute` take a duration: a number with a unit, combinable (`1d12h`): `s`, `sec`, `m`, `min`, `h`, `hr`, `d`, `w`, `mo` (30 days), or `y` (365 days), also in the plural or written out (`5mins`, `3days`). The first word made only of such terms is taken, anywhere in the arguments; other words (`h4x`, `m8`) stay in the reason. Without one they are permanent. The answer names the duration, or says that it is permanent.
- `/punish` always uses the type's configured duration; a duration word becomes part of the reason.
- `/punish` takes the configurable types (ordinal 6 and up, [Permissions](Permissions#punishment-types)); names match case-insensitively and may have up to 4 words: `/punish Steve Chat Abuse spam in chat -severe`. Use `/kick`, `/mute`, `/ban`, and `/blacklist` for the fixed types.
- `/kick` needs the player online, as does Kick in the panel; for anyone else it answers `That player is not online.` and records nothing.
