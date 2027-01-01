# Permissions

Permissions belong to roles, edited in Panel > Settings > Staff > Roles or the in-game staff menu. They apply in the panel and in game; Bukkit permission plugins do not grant them. A permission grants everything under it (`punishment.modify` includes `punishment.modify.pardon`), except the two ticket note permissions.

- The owner always has role Super Admin and every permission, without an invitation.
- Roles are ranked: Super Admin 0, Admin 1, Moderator 2, Helper 3, custom roles after. Staff manage only roles and members ranked below their own, and grant only permissions they hold: a role that has any other permission cannot be given to anyone, and a role save that adds one is refused as a whole, while permissions the role already holds stay.
- Default roles are created once; later edits are yours.
- A role needs a name; its description is optional.
- A role is deleted only while no staff member has it; give its members another role first.

## Staff team

https://github.com/user-attachments/assets/86094b75-3b7e-4f5d-bbb5-5a3705dfe535

1. Settings > Staff > Members > Invite staff: their email and a role. Without SMTP the invitation link is shown in the panel and printed to the console; it lasts 24 hours.
2. Settings > Staff > Roles: what each role may do (table below).
3. Settings > Account > Security: set up an authenticator app and save the recovery codes.
4. Add passkey in the same place (needs HTTPS or `localhost` at the Panel URL, which must be a domain name, not an IP address).
5. Settings > Staff > Sign-in: Require two-factor authentication for all staff, then Save. Staff without an authenticator or passkey add one at their next sign-in.
6. Sign in with a passkey next time ([Email and Sign-in](Email-and-Sign-in)).

- The invited person opens the link, chooses the display name players see, and clicks Join; with email and password sign-in they also choose a password.
- Nobody can rename themselves after that. Staff with `admin.staff.manage.members` (Admin and Super Admin by default) change the display name of members ranked below them, and their own, with Edit member in Settings > Staff > Members. The audit log keeps the old and the new name.
- A display name has 1 to 64 characters: letters of any alphabet, numbers, single spaces, `_`, `-`, and `.`. Links, role names, and names another staff member already has are refused. A single word cannot mix Latin with Cyrillic or Greek letters, but `Иван Smith` is fine. Names from before this rule keep working.
- Ticket replies and notes belong to the staff account, so they show its current name.
- An invitation works only while the person who sent it could still send it; after they lose their role, send it again.
- An account another staff manager assigns gets the in-game permissions, but `/modl panel` works only after the member links it with `/modl link`.

## Default roles

| Permission | Allows | Super Admin | Admin | Moderator | Helper |
|---|---|---|---|---|---|
| `admin.settings.view` | View settings (all `view.*` below) | yes | yes | | |
| `admin.settings.view.punishments` | View punishment types and thresholds | yes | yes | | |
| `admin.settings.view.content` | View knowledgebase, homepage cards, public site theme, media | yes | yes | | |
| `admin.settings.view.storage` | View uploads in Settings > System > Storage | yes | yes | | |
| `admin.settings.modify` | Change settings: webhooks, ticket forms, appeals, labels, quick replies, AI moderation (all `modify.*` below) | yes | | | |
| `admin.settings.modify.punishments` | Change punishment types and thresholds | yes | | | |
| `admin.settings.modify.content` | Change knowledgebase, homepage cards, public site theme, media | yes | | | |
| `admin.settings.modify.storage` | Change upload limits, move uploads, retry a move | yes | | | |
| `admin.staff.manage` | Staff tab (both below) | yes | yes | | |
| `admin.staff.manage.members` | Invite, rename, remove, and reassign staff | yes | yes | | |
| `admin.staff.manage.roles` | Create, edit, and delete roles, in the panel and in game; the limits for notes and warnings | yes | yes | | |
| `admin.audit.view` | All three below | yes | yes | | |
| `admin.audit.view.dashboard` | Dashboard; its recent tickets also need `ticket.view.all`, its recent punishments the player view rule | yes | yes | | |
| `admin.audit.view.analytics` | Audit page: Overview, Tickets, and Players tabs, and the punishment charts | yes | yes | | |
| `admin.audit.view.logs` | Audit page: Staff and Log tabs and the punishment list | yes | yes | | |
| `admin.audit.rollback` | Roll back punishments and run bulk audit actions (bulk pardon, bulk expiry); owner only, cannot be granted | yes | | | |
| `punishment.view` | Player profiles, punishments, linked accounts; `/inspect`, `/history`, `/notes`, `/alts` | yes | yes | yes | yes |
| `punishment.modify` | All `modify.*` below; edit player records; label replays; delete voice clips | yes | yes | yes | |
| `punishment.modify.pardon` | Pardon; `/pardon`, `/unban`, `/unmute`; approve an appeal that pardons; with `duration`, shorten | yes | yes | yes | |
| `punishment.modify.duration` | Lengthen; shortening also needs `pardon` | yes | yes | yes | |
| `punishment.modify.note` | Notes on punishments | yes | yes | yes | |
| `punishment.modify.evidence` | Add evidence | yes | yes | yes | |
| `punishment.modify.options` | Toggle alt-blocking, stat wipe, and whether a mute covers voice chat | yes | yes | yes | |
| `punishment.modify.tickets` | Link tickets to punishments. Linking reports to a new punishment closes them, so it needs `ticket.close.all` as well; closing or reopening the linked reports of an existing one needs it too | yes | yes | yes | |
| `punishment.apply.<ordinal>` | Issue that punishment type (one per type) | yes | yes | all but 5 | |
| `player.note` | Notes on player profiles | yes | yes | yes | yes |
| `player.warn` | `/warn` | yes | yes | yes | yes |
| `replay.share` | Create and revoke public replay links ([Replays](Replays#share-links)); also needs the player view rule | yes | yes | | |
| `voice.listen` | Listen to and download voice clips, and see on a ticket whose clips they are and how long ([Voice Chat](Voice-Chat#listening)); also needs the player view rule | yes | | | |
| `voice.share` | Create and revoke public voice clip links ([Voice Chat](Voice-Chat#sharing)); also needs the player view rule | yes | | | |
| `ticket.view.all` | View tickets and appeals, without internal notes; the panel's Tickets page and the dashboard's updates on assigned tickets; receive ticket and report alerts in game; open the in-game Reports and Tickets menus, linked tickets, and `/reports` | yes | yes | yes | yes |
| `ticket.view.all.notes` | View internal staff notes on tickets (granted on its own) | yes | yes | yes | yes |
| `ticket.reply.all` | Reply to tickets, assign them to any staff member (shows the names of all staff), dismiss AI suggestions | yes | yes | yes | yes |
| `ticket.reply.all.notes` | Add internal staff notes to tickets (granted on its own) | yes | yes | yes | yes |
| `appeal.modify` | Decide appeals, together with the punishment permission of the decision: `pardon` to approve, `pardon` and `duration` to reduce, `punishment.modify` to reject; `ticket.reply.all` or `punishment.modify` serve instead of it | yes | yes | yes | yes |
| `ticket.close.all` | Close, reopen, and lock tickets; resolve and dismiss reports in game; apply AI suggestions | yes | yes | yes | |
| `ticket.manage` | Both below | yes | yes | yes | |
| `ticket.manage.tags` | Add and remove ticket tags | yes | yes | yes | |
| `ticket.manage.hide` | Hide tickets from players: their link then shows the ticket as not found, it leaves their in-game list, and they get no more notices or emails about it | yes | yes | yes | |
| `staff.chat.toggle` | `/chat toggle` | yes | yes | | |
| `staff.chat.clear` | `/chat clear` | yes | yes | | |
| `staff.chat.slow` | `/chat slow` | yes | yes | | |
| `staff.modactions` | `/staffmode`, `/vanish`, `/freeze`, `/target`, `/replay` | yes | yes | yes | |
| `staff.intercept` | `/interceptnetworkchat` | yes | yes | | |
| `staff.chatlogs` | `/chatlogs` | yes | yes | yes | |
| `staff.commandlogs` | `/commandlogs` | yes | yes | yes | |
| `staff.voicelogs` | The Voice log in the player window's Voice tab ([Live Moderation](Live-Moderation#live-voice)); also needs the player view rule | yes | | | |
| `voice.watch` | `/watchplayer` and Watch voice chat in the player window's Voice tab; the watch list of [Live Moderation](Live-Moderation#watch-list) | yes | | | |
| `voice.capture` | `/voiceclip status`, `/voiceclip capture`, and `/voiceclip attach` ([Voice Chat](Voice-Chat#staff-captures)); also needs the player view rule | yes | | | |

Owner only, whatever the role:

| Area | Actions |
|---|---|
| Panel | Settings > General > Panel (including server icons), the API key and server keys, email, player addresses, setup, and imports |
| Staff | Sign-in settings, password reset links, and second-factor resets |
| System | Database, updates, status, retention changes, the S3 connection and its test, and removing old storage copies |
| AI | The AI, transcription, and screening connections, report transcription and voice report analysis, and the live moderation modes and voice scope |
| Voice | Voice evidence settings (who is buffered, the window, and the speakers in staff captures), keeping a clip, and exporting, deleting, or exempting a player's voice data |
| Audit | Rolling back punishments, bulk pardon, and bulk expiry |
| Public site | Custom CSS |

`/modl reload` and Reload modl in the in-game settings menu need the owner or the console.

Notes:
- Viewing players, including the panel's Lookup, needs `punishment.view`, `punishment.modify`, or any `punishment.apply.<ordinal>`. The same rule opens replays; a replay is public only through a share link, which `replay.share` creates and revokes.
- Replying to an appeal needs `ticket.reply.all`, like any ticket.
- `modl.voice.exempt` is a server permission, not a role permission: a player who holds it on a Paper or Folia server is never buffered for voice evidence ([Voice Chat](Voice-Chat#privacy)). modl reads no server permissions on Fabric, NeoForge, or Forge, so only the player window's Exempt from voice recording applies there.
- Each ticket change needs its own permission: replying, assigning, and editing details `ticket.reply.all`, status and lock `ticket.close.all`, visibility `ticket.manage.hide`, tags `ticket.manage.tags`, internal notes `ticket.reply.all.notes`; bulk ticket changes need `ticket.close.all` plus the permission of each change (assigning in bulk also needs `ticket.reply.all`).
- Linking a report to a punishment closes it, and unlinking reopens it, only when the report names the punished player. Punishing from a report's reply box closes the report with the drafted reply, which also needs `ticket.reply.all`; without it the report closes with the standard acceptance line.
- Shortening a punishment (including an appeal reduction, and switching alt-blocking off while it holds automatic linked bans) needs `punishment.modify.duration` and `punishment.modify.pardon`. The console may always shorten. A punishment that has ended keeps its duration; issue a new one instead.
- In game, punishment, pardon, and warning notices reach only staff who can view players; ticket and report alerts only staff with `ticket.view.all`.

## Punishment types

`punishment.apply.<ordinal>` uses the type's ordinal, which never changes when a type is renamed. Defaults:

| Ordinal | Type | Kind | Command |
|---|---|---|---|
| 0 | Kick | fixed, not appealable | `/kick` |
| 1 | Manual Mute | fixed | `/mute` |
| 2 | Manual Ban | fixed | `/ban` |
| 3 | Security Ban | fixed | |
| 4 | Linked Ban | fixed, applied automatically for ban evasion; ends with the ban it links to, and is pardoned and changed with it | |
| 5 | Blacklist | fixed, not appealable | `/blacklist` |
| 6 | Chat Abuse | social, mute | `/punish` |
| 7 | Anti-Social | social, mute | `/punish` |
| 8 | Targeting | social, ban | `/punish` |
| 9 | Bad Content | social, ban | `/punish` |
| 10 | Bad Username | social, ban until username change | `/punish` |
| 11 | Bad Skin | social, ban until skin change | `/punish` |
| 12 | Team Abuse | gameplay, ban | `/punish` |
| 13 | Game Abuse | gameplay, ban | `/punish` |
| 14 | Cheating | gameplay, ban | `/punish` |
| 15 | Game Trading | gameplay, ban | `/punish` |
| 16 | Account Abuse | gameplay, ban | `/punish` |
| 17 | Systems Abuse | gameplay, ban | `/punish` |

A silent punishment is not announced publicly; staff are still notified. In Settings > Moderation > Punishment types:

- Punishments are silent by default, on the General tab (off by default), makes every punishment on your network silent.
- Silent by default, in the settings of a type, does it for that type only. It is on for Security Ban and Linked Ban, so automatic linked bans are not announced until you turn it off, and off for every other type.

Both cover commands, the in-game menu, the panel, the API, and automatic punishments, but not `/warn`. Staff can still announce a single punishment with [`-public`](Commands#punishment-arguments), or by turning Silent off in the menu or the panel. Punishments issued before a change stay as they are.

In Settings > Moderation > Punishment types, types 6 and up can be renamed, edited, and deleted, and types 1 to 4 configured but not renamed or deleted; Kick and Blacklist cannot be changed. A new type gets the ordinal after the highest ever used; deleted ordinals are not reused. Every Mute or Ban duration a type uses needs a length of at least 1; only Permanent mute and Permanent ban have none. On the General tab, under Escalation, medium starts at 1 to 9,999 points, habitual is always higher (up to 10,000), and points expire after 1 to 60 months. A punishment's points count from the moment it is issued, also while it waits behind another ban or mute, until the expiry period after it ends; kicks and pardoned or rolled-back punishments earn none.

Every type whose durations include a mute, and Manual Mute, has a Mutes setting: Chat, Chat and voice (the default), or Voice. Chat and voice mutes voice chat too unless staff turn the Voice option off when they apply the mute; Chat mutes only chat unless staff turn the option on; Voice never blocks chat or muted commands. Staff with `punishment.modify.options` switch voice on or off on a mute later. Existing mutes follow their type, so they start muting voice chat as soon as a voice plugin is installed ([Voice Chat](Voice-Chat#voice-mutes)). A plugin older than 3.0.0 enforces a Voice mute as a chat mute.

A ban until skin change needs the player's Mojang skin: it is refused for players without one (offline mode, Floodgate) and ignores skins set by plugins such as SkinsRestorer. On an offline-mode server a new name is a new player with a new UUID, so a ban until username change never lifts on the old account and does not cover the new one.
