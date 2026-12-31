# Placeholders

## In-game messages

Put only the keys you change in `plugins/modl/locale/<locale>.yml`; they are merged over the bundled text, so later updates still reach every other message. Run `/modl reload`. Bundled texts: `minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/` in the repository.

- Colors and styles: `&` codes (`&c`, `&l`), or MiniMessage tags: `<red>`, `<#ff8800>`, `<color:#ff8800>`, `<bold>` (`<b>`, `<i>`, `<u>`, `<st>`, `<obf>`), and `<reset>`. `<br>` and `<newline>` break the line.
- Chat messages also take `<click:open_url:...>`, `<click:run_command:...>`, `<click:suggest_command:...>`, `<click:copy_to_clipboard:...>`, and `<hover:show_text:'...'>`; `http://` and `https://` addresses become links by themselves. Gradients, rainbow, and the other MiniMessage tags are removed.
- Typed text is shown as typed, without applying its `&` codes or tags: chat, report content, staff notes, warning reasons, and issued reasons in staff menus and prints.
- Placeholders are `{name}`. A message only receives the placeholders its default text uses.
- A missing key shows `Missing locale: <key>` (`Missing locale list: <key>` for a list) and is logged once.

### Punishment messages

`punishment_types.ordinal_<n>.player_notification` (lines shown to the punished player, kick or ban screen, and mute notice) and `.public_notification` (broadcast). Types without their own entry use `punishments.player_notification.*` and `punishments.public_notification.*`.

| Placeholder | Player | Public | Value |
|---|---|---|---|
| `{target}` | yes | yes | Player name (for the player, the word in `punishment_words.you`) |
| `{reason}`, `{description}` | yes | yes | Player-facing reason: the reason typed for a Kick, Manual Mute, or Manual Ban; otherwise, or when none was typed, the type's player description (Settings > Moderation > Punishment types); `locale_config.default_reason` when the type has none |
| `{duration}` | yes | yes | Time left, or the permanent word |
| `{id}` | yes | yes | Punishment id |
| `{appeal_url}` | yes | yes | Panel address + `/appeal` |
| `{temp}` | yes | yes | `temporarily` or `permanently` |
| `{issued}` | yes | | Issue date (`locale_config.date_format`) |
| `{issuer}` | yes | | Staff name |
| `{player_description}` | yes | | Player description of the type |
| `{tense}`, `{tense2}` | yes | | `have been`/`are`, `has been`/`is` |
| `{for_duration}` | yes | | ` for 3d` on timed punishments, empty otherwise |
| `{channels}` | yes | | The channels a mute covers, from `mute.channels` (`in chat`, `in voice chat`, `in chat and voice chat`) |
| `{will_expire}` | yes | | Expiry line on timed punishments, empty otherwise |
| `{duration_formatted}`, `{mute_duration_formatted}` | yes | | Alternative expiry texts |

The words behind `{target}` for the player, `{tense}`, `{temp}`, and the expiry texts are in `punishment_words`.

### Other messages

`punishments.appeal_code` is the line with an [appeal code](Appeals#appeal-codes), below the ban message or in chat. It takes `{id}` (punishment id) and `{code}`; keep both.

Other messages take the placeholders their default text in `en_US.yml` uses. Staff join, leave, switch, and verified notices, chat management broadcasts, the staff list, and the freeze, staff mode, and vanish broadcasts also accept `{in-game-name}`.

## Plugin files

| Where | Placeholders |
|---|---|
| Every message in `locale/<locale>.yml` | `{command_modl}`, `{command_pardon}`, `{command_chat}`, `{command_verify}`, `{command_target}`, `{command_replay}`: the first name of that command in `commands` in `config.yml` |
| `config.yml` `staff_chat.format` | `{player}`, `{panel-name}`, `{message}` |
| `config.yml` `locale_config.duration_format` | `{days}`, `{hours}`, `{minutes}`, `{seconds}` |
| `server-features.yml` `stat-wipe-commands` | `{player}`, `{uuid}` |
| `staff_mode.yml` `staff_scoreboard` | `{player_name}`, `{server}`, `{online}`, `{max_players}`, `{date}`, `{vanish}`, `{vanish_status}`, `{vanished}`, `{staff_online}` |
| `staff_mode.yml` `target_scoreboard` | the above plus `{target_name}`, `{target_health}`, `{target_ping}`, `{freeze_status}` |
| `punish_gui.yml` slot `description` | `{staff-description}`, `{social-status}`, `{gameplay-status}`, `{social-status-line}`, `{gameplay-status-line}`, `{social-points}`, `{gameplay-points}`, `{click-hint}` |
| `report_gui.yml` slot `description` | `{click-hint}` |

## Panel

| Where | Placeholders |
|---|---|
| Discord webhook, new ticket (Settings > General > Webhooks) | `{{id}}`, `{{type}}`, `{{title}}`, `{{priority}}`, `{{category}}`, `{{submittedBy}}`, `{{ticketUrl}}`, `{{panelUrl}}` |
| Discord webhook, new punishment | `{{id}}`, `{{playerName}}`, `{{playerUuid}}`, `{{type}}`, `{{severity}}`, `{{reason}}`, `{{duration}}`, `{{issuer}}`, `{{ticketId}}`, `{{playerUrl}}`, `{{panelUrl}}` |
| Discord webhook, audit log | `{{user}}`, `{{action}}`, `{{target}}`, `{{details}}`, `{{auditUrl}}`, `{{panelUrl}}` |
| Quick replies (Settings > Tickets > Quick replies) | `{reported-player}`, filled in when staff pick the reply in the reply box |

A placeholder without a value, such as `{{reason}}` for a punishment given without a reason, becomes empty, and an embed field that ends up empty is left out; keep labels like "Reason" in the field name rather than in the value. Values are shown as plain text: Discord formatting in a ticket subject or a reason has no effect. Formatting in your own template works.

Webhook events share one Discord message every 5 seconds, with up to 9 events each. While Discord does not answer, modl keeps up to 100 events and tries again every 30 seconds; the next message counts the ones it could not keep. Mentions are limited to the configured role. Staff show by username, the owner without a staff account as `Admin`, never by email. The webhook URL is write-only. The avatar URL must be an http or https URL; leave it empty to use the current panel icon, if one is set, so a replaced or removed icon applies to the next message.

## Not supported

- PlaceholderAPI: modl provides no expansion and does not resolve PlaceholderAPI placeholders in its messages.
- Email texts and the AI prompt are not editable.
