# Plugin Files

Everything under `plugins/modl/` on every platform (`config/modl/` on Fabric, NeoForge, and Forge). Files are created on the first start; an update adds new options without touching your values.

## Files and folders

| Path | Where | Holds | Applies |
|---|---|---|---|
| `connection.yml` | all | Mode and panel connection ([Configuration](Configuration#connectionyml)) | restart (`remote` on a `behind-proxy` server: `/modlserver reload`) |
| `config.yml` | servers running the core | In-game behavior (below) | restart; `/modl reload` for some |
| `locale/<locale>.yml` | servers running the core, and `behind-proxy` servers for their own messages | Message overrides you create, only the keys you change ([Placeholders](Placeholders)) | `/modl reload` (`/modlserver reload` on `behind-proxy` servers) |
| `punish_gui.yml` | servers running the core | `/punish` menu slots | `/modl reload` |
| `report_gui.yml` | servers running the core | `/report` menu slots | `/modl reload` |
| `server-features.yml` | Minecraft servers, not proxies | Staff mode, freeze, anticheat reports, stat wipes | `/modlserver reload` (server-name needs a restart) |
| `staff_mode.yml` | Minecraft servers, not proxies | Staff and target hotbars and scoreboards | `/modlserver reload` |
| `setup-code.txt` | panel host | Current setup code, until it is used | |
| `lib/` | all | Runtime libraries (downloaded) | |
| `server/modl-embedded-<version>.zip` | panel host | The panel, put there by hand (no download needed); checked against the plugin jar on every start, other versions are removed | |
| `server/lib/` | panel host | Panel libraries (downloaded) | |
| `server/logs/server.log` | panel host | Full panel log, 10 MB, 4 older files | |
| `data/` | panel host | Database, uploads, backups, updates; the panel modl downloads itself is kept in `data/updates/versions/<version>/` ([Database and Storage](Database-and-Storage)) | |
| `updates/` | all | The downloaded update, the previous plugin or mod file, and `plugin-update.json` ([Updating](Updating)). Do not delete it during an update | |
| `replays/` | Paper, Folia, Spigot | Replays being written or uploaded, owner-only ([Replays](Replays#recording)) | |
| `voice/` | Minecraft servers with a voice chat plugin, not proxies | Voice clips being written or uploaded, owner-only, deleted after every upload; leftovers go after 24 hours or above 128 MB ([Voice Chat](Voice-Chat#reports)) | |
| `import/` | servers running the core | Working files of a running `/modl import`, owner-only, deleted when it ends ([Migrating from Other Plugins](Migrating-from-Other-Plugins)) | |
| `staff-custody/`, `staff-mode-returns.txt` | Minecraft servers, not proxies | Inventories and return points saved during staff mode, owner-only. Do not delete them; `.kept` files are copies modl did not restore, left for you to check | |

Servers running the core: standalone servers and proxies (`embedded`, `remote`). A `behind-proxy` server uses `connection.yml`, `server-features.yml`, and `staff_mode.yml`, plus `locale` and `update_checker` from a `config.yml` you add and `locale/<locale>.yml` overrides for its own messages (`/modlserver reload` applies them); its commands come from the proxy.

## config.yml

| Key | Default | Meaning |
|---|---|---|
| `server.name` | `Server 1` | Name of this server in chat and command logs, reports, and staff lists. It does not rename the panel. |
| `server.query_mojang` | `false` | Look up unknown player names at Mojang. |
| `locale` | `en_US` | `en_US`, `de_DE`, `es_ES`, `fr_FR`, `hi_IN`, `it_IT`, `ja_JP`, `nl_NL`, `pt_BR`, `ru_RU`, `zh_CN`. Restart after changing. |
| `staff_chat.enabled` | `true` | Staff chat. |
| `staff_chat.prefix` | `!` | Chat prefix that sends to staff chat. Empty turns the prefix off. |
| `staff_chat.format` | `&b[Staff] &f{player}: &7{message}` | Also takes `{panel-name}`. |
| `staff_2fa.enabled` | `false` | Staff must confirm a `/verify` link before staff commands; valid 7 days per IP. |
| `chat_management.clear_lines` | `100` | Blank lines sent by `/chat clear`, at most 500. |
| `realtime.enabled` | `true` | Live push from the panel. Off falls back to a sync once a minute, so bans and mutes reach online players up to a minute late. |
| `staff_mode.vanish_on_enable` | `true` | Vanish on entering staff mode. |
| `staff_mode.hide_vanished_deaths` | `true` | No death message when the victim or the killer is vanished, including arrows and pets of a vanished player. On a network, set it on the proxy; it applies on every server. |
| `panel_login.allow_offline_mode` | `false` | Allow `/modl panel` on servers that do not verify accounts. Only if players are authenticated another way. |
| `proxy.packet_interception` | `auto` | Proxies: `auto`, `enabled`, `disabled`. Needs PacketEvents on the proxy. `auto` turns off next to plugins that rewrite packets, such as LimboAPI. Another value prints a warning and counts as `auto`; `on` and `off` work too. |
| `update_checker.enabled` | `true` | One update notice at start; `false` also stops a built-in panel's checks and turns `update_checker.install` off. |
| `update_checker.install` | `true` | This server installs the panel's version by itself with its next restart. `false`: replace the file by hand ([Updating](Updating#keep-a-server-from-updating)). Restart. |
| `command_sources.command_blocks` | `false` | Paper, Folia, Spigot, Fabric, NeoForge, and Forge: command blocks and command block minecarts run modl commands as the console ([Commands](Commands#command-blocks-and-execute-as)). |
| `command_sources.execute_as` | `false` | `/execute as <player>` runs modl commands as that player, with their staff role and `/verify` state. Anyone who can use `/execute` can then act as any online player, staff included. Fabric, NeoForge, Forge, and 1.8 to 1.12 from every sender, Paper and Folia 1.13 and newer only in command blocks, Spigot 1.13 and newer never ([Commands](Commands#command-blocks-and-execute-as)). |
| `muted_commands` | `msg tell w whisper m pm message r reply me teammsg tm` | Commands muted players cannot use, without the slash. Plugin prefixes (`essentials:msg`) and every alias the server knows for a listed command are blocked too; a proxy cannot see a backend server's aliases. |
| `redacted_commands` | `[]` | Extra commands whose arguments are hidden from command logs. Login, register, password, PIN, email, and 2FA commands of common auth plugins, `/modl link`, and `/tclaim` are always hidden, including through the aliases their plugins register and when another command runs them (such as `/sudo <player> login`), and so is everything after a `password`, `pass`, `token`, or `secret` argument (`token=...`, `--token=...`, or `--token ...`). |
| `logging.chat`, `logging.commands` | `true` | Store chat and commands for the in-game `/chatlogs` and `/commandlogs`. The text of private messages is shown as `[REDACTED]` (see `live_moderation.private_message_commands`). Chat reports still capture recent chat with chat logging off. |
| `logging.never_logged_commands` | `[]` | Commands never stored, matched like `muted_commands`. |
| `live_moderation.private_message_commands` | `msg tell w whisper m pm message: 2`, `r reply: 1` | Private message commands checked by the chat rules of [Live Moderation](Live-Moderation#chat-rules), matched like `muted_commands`. Each command maps to the word where its message starts: 2 when the first word is the recipient, 1 for replies. A blocked message is not sent. The message text of these commands is hidden from command logs; on a proxy, add the aliases your backend servers use. Entries you remove stay removed; write `{}` for none. |
| `commands.<name>` | see [Commands](Commands) | Aliases, separated by `\|`; the first is the main name. Empty disables the command. Restart. |
| `locale_config.default_reason` | `No reason specified` | Shown to staff in game (menus, prints, and notices) in place of a missing punishment reason, and the text of an imported warning that has none. The punished player sees the type's player description instead and this text only when the type has none (see [Placeholders](Placeholders#punishment-messages)). |
| `locale_config.date_format` | `MM/dd/yyyy HH:mm` | Java `SimpleDateFormat` pattern. An invalid one uses the default and logs one warning. |
| `locale_config.timezone` | server zone | e.g. `UTC`, `Europe/London`, `EST`. An unknown zone uses the server zone and logs one warning. |
| `locale_config.duration_format.*` | `{days}d` ... `permanent` | Duration words. |
| `standing_gui.*.item` | | Items of the `/standing` menu. |
| `punishment_type_items_by_ordinal` | | Item per punishment type in menus. Entries you remove stay removed; write `{}` for none. |
| `debug` | `false` | Verbose logs. |

`/modl reload` (or Reload modl in the in-game settings menu) rereads `locale/<locale>.yml`, the punishment types, both menu files, `command_sources`, `muted_commands`, `live_moderation`, `logging`, `redacted_commands`, `punishment_type_items_by_ordinal`, `staff_mode.vanish_on_enable`, `staff_mode.hide_vanished_deaths`, `panel_login.allow_offline_mode`, and `standing_gui`. Restart for everything else. When `config.yml` or a menu file is not valid YAML, the reload answers with the file and the line, changes nothing, and the previous settings stay active.

## punish_gui.yml

Slots `1` to `14` are the fourth and fifth rows of the `/punish` menu, 7 per row. Items show the type's name from the panel, so renamed, added, and deleted types appear in the menu without a reload.

| Slot key | Default | Meaning |
|---|---|---|
| `enabled` | `false` | `false` keeps the slot empty and hides the type its `ordinal` names. |
| `ordinal` | | Punishment type shown in this slot ([Permissions](Permissions#punishment-types)). |
| `item` | `punishment_type_items_by_ordinal`, else paper | Item. |
| `description` | staff description, offender level of the type's category, and click hint | Lore ([Placeholders](Placeholders)). |

Types from ordinal 6 that no slot names fill the free slots in ordinal order: slots missing from the file and slots whose type no longer exists. Types beyond the 14 slots are left out of the menu; `/punish <player> <type>` still issues them.

## report_gui.yml

Slots `1` to `14` are the third and fourth rows of the `/report` menu, 7 per row. The default categories take their texts from `locale`, so the menu follows the server's language.

| Slot key | Default | Meaning |
|---|---|---|
| `enabled` | `false` | `false` keeps the slot empty. |
| `item` | paper | Item. |
| `category` | | Locale entry `messages.report_categories.<category>` that gives the name and description: `chat_abuse`, `anti_social`, `username_or_skin`, `cheating`, `game_rule_violation`, `exploits`, `stats_boosting`, or `other`. |
| `title` | the category's name | Name shown in the menu and sent as the report reason. |
| `description` | the category's description and click hint | Lore ([Placeholders](Placeholders)). |
| `chat-report` | `false` | Offer to attach the reported player's chat. |
| `replay-capture` | `false` | Offer a replay capture while the reported player is being recorded. |

The `info` item takes `item`, `title`, and `description`; without them it shows `messages.report_info_title` and `messages.report_info_lore`. A `title` or `description` written in the file is shown as written, in every locale.

## server-features.yml

| Key | Default | Meaning |
|---|---|---|
| `server-name` | `""` | This server's name in the proxy config, the same as its server key's name. Required behind a proxy; a standalone server takes its name from `config.yml` `server.name`. |
| `stat-wipe-commands` | `clearstats {player}` | Console commands run on a stat wipe; `{player}`, `{uuid}`. The default is a placeholder: replace it with the commands of your stats plugins, or with `[]` on a server without stats. A blank value runs the default command. The player's first join after the ban is refused with a re-log message while the commands run. A command that is unknown or refused leaves the wipe pending, and the console names it; on a server without a proxy the player can then join, and the wipe runs again at a join after this list changes (`/modlserver reload`) or the server restarts. On a network every connected server behind the proxy runs the wipe, and it stays pending until each of them has run its commands. The player sees the re-log message for up to 30 seconds and can join after that while the wipe is still pending. A retry runs only the commands that failed, but this record is kept in memory, so after a restart a wipe can run again: use commands that are safe to run twice. |
| `report-cooldown` | `60` | Seconds between auto reports per player, also when the player leaves and joins again. A report the panel did not take is tried again at a later flag, after 5 seconds and then at growing intervals up to the cooldown. |
| `report-violation-threshold.default` | `10` | Violations within 10 minutes before a report; per check name also possible. |
| `debug` | `false` | Verbose logs. |

Replays and the anticheat integration are set in the panel ([Replays](Replays)), not in this file. A value of the wrong type is named in the console and the default applies.

## staff_mode.yml

| Key | Meaning |
|---|---|
| `staff_hotbar`, `target_hotbar` | Items by slot, `0` to `8`: `item`, `name`, `lore`, and `action`; an item that toggles also takes `toggle_item`, `toggle_name`, and `toggle_lore`. |
| `action` | `target_selector`, `vanish_toggle`, `staff_menu`, `random_teleport`, `freeze_target`, `stop_target`, `inspect_target`, `open_inventory`, `teleport_to_target`, or `hackreport_target`, in either hotbar. |
| `staff_scoreboard`, `target_scoreboard` | `enabled`, `title`, and `lines` ([Placeholders](Placeholders#plugin-files)). |

With a wrong value, such as another slot or action, modl starts with the bundled file, and a reload keeps the previous settings; the console names the value.

## Messages

All in-game messages, including staff mode, freeze, and `/modlserver` on Paper (section `server_features`), follow `locale` and the overrides in `locale/<locale>.yml` ([Placeholders](Placeholders)). No locale file is written; the bundled texts are in `minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/` in the repository.
