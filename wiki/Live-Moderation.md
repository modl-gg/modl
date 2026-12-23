# Live Moderation

Live moderation checks chat as it is sent, without waiting for a report. It runs in three steps: chat rules on the server that runs the core, screening by a moderation service, and escalation to the AI model of [AI Moderation](AI-Moderation). What it finds goes onto automod tickets for staff, and outcomes that have proven themselves can mute on their own.

Settings > Moderation > Live moderation. Viewing needs `admin.settings.view`, rules and outcomes need `admin.settings.modify`, and the modes and the voice scope are owner only. Changes are audited.

## Modes

| Chat mode | Does |
|---|---|
| Off (default) | nothing is checked |
| Measure | chat rules apply; screening runs and is counted; nothing is ticketed and no alerts are sent |
| Observe | findings go onto automod tickets for staff to review |
| Act | as Observe, and outcomes set to Act mute on their own |

Chat logging must be on (`logging.chat` in `config.yml`); the page warns while no server logs chat. Live moderation checks the logged chat lines, which reach the panel in batches every 3 seconds. Voice offers Off, Measure, and Observe; it needs live transcription ([Transcription](Transcription)).

## Chat rules

Rules run on the server that runs the core (the proxy on a network) before the message is delivered, for every player except linked staff. They also cover private messages sent with the commands of `live_moderation.private_message_commands` in `config.yml` ([Plugin Files](Plugin-Files#configyml)), replies such as `/r` included; private messages are never sent to screening.

| Action | Player sees |
|---|---|
| Block | the message is not sent; `live.blocked` |
| Warn | the message is sent; `live.warned` |
| Flag | nothing; the line is marked for screening |
| Off | the rule is ignored |

| Rule | Limit |
|---|---|
| Term lists, each with a match (whole word, anywhere, word start, or word end), an action, and an outcome | 20 lists, 1,000 terms of 64 characters in all |
| Allowed terms, never matched | part of the 1,000 terms |
| Patterns (RE2 regular expressions), each with an action and an outcome | 50 patterns of 256 characters |
| Heuristics: message rate, repeated and similar messages, capital letters, links outside the allowed hosts, IP addresses, and new accounts | each with an action, a threshold, and a window |
| Allowed link hosts | 200 hosts |

Matching ignores case, accents, and common letter swaps (`h3ll0` matches `hello`). Test (10 per minute) runs a line through the rules on the page, without saving. A message that another plugin changed after modl checked it keeps its delivery but loses its rule hits.

## Screening and escalation

| Step | Sends | Set up |
|---|---|---|
| Screening | each logged chat line, with no player names, in batches the provider accepts | the screening connection on the same page (owner only): a moderation API or a guard model; thresholds per category of the connected kind (default 80%) and the window (10 seconds, 5 to 30) |
| Escalation | the flagged line and the server's recent chat (20 lines, 120 seconds by default), players named by handles | the AI connection of [AI Moderation](AI-Moderation); off by default |

| Escalation limit (default) | Range |
|---|---|
| 200 calls per hour | 1 to 100,000 |
| 2,000 calls per day | 1 to 1,000,000 |
| 1,000,000 tokens per day | 1 to 1,000,000,000 |
| 1 call at a time | 1 to 8 |
| 300 seconds between escalations of one player | 0 to 86,400 |

As a budget fills, live moderation steps down: at 70% only severe signals are escalated, at 90% only reports are analyzed, and at 100% escalation pauses until the window ends and flags are only counted. Reports keep their own budget.

## Outcomes

Each AI punishment type of [AI Moderation](AI-Moderation) gets a row: Flag (a ticket for staff, the default) or Act (a mute of 5 to 60 minutes, chat only). Act can be chosen only after staff decided at least 50 episodes of that outcome in the last 30 days and at least 90% of them agreed (Wilson lower bound). An Act outcome mutes only when the model is confident and quotes the player's own chat. A change to the rules, the screening connection or its thresholds, the window, or the live model starts the count again, and until it is met again findings wait for staff. A row that falls below the bar is set back to Flag with a console line and an audit entry. The decided and agreed counts show on the row.

- Self-harm and threats send an alert to staff with `ticket.view.all` (in game, and to the webhook when automod tickets go there), at most once per player per hour, with the player name and the server only.
- Automod tickets per day: 50 (1 to 1,000) new tickets. Beyond it, new findings are counted, not ticketed.
- Open tickets without escalation: a moderation API score at or above the set value (default 97%) opens a ticket even while escalation is off or paused. Not offered for a guard model, whose scores never open a ticket without escalation.
- Send automod tickets to webhooks: off by default; when on, a summary of the episodes is sent every 10 minutes.

## Automod tickets

Each player has one open automod ticket per outcome, a chat ticket named `Automod: <player>`; it closes after 14 days without a new finding. Every finding is an episode on it, with the chat lines, the model's reason, and the suggested outcome. Staff with `ticket.close.all` and the type's `punishment.apply.<ordinal>` Apply an episode, which issues the punishment; Dismiss needs `ticket.reply.all`. On an episode that already muted, Apply confirms the mute (`punishment.modify`) and Dismiss pardons it (`punishment.modify.pardon`). Applying counts as agreed, dismissing as disagreed, and so does closing the ticket with episodes left undecided. An episode left alone until its ticket closes after 14 days is not reviewed and does not count. A ticket holds up to 50 episodes; later ones are counted on the ticket. No in-game report alert is sent for automod tickets.

## Raids

| Signal (default) | Range |
|---|---|
| Flagged players: 5% of online players, at least 5, within 60 seconds | 1 to 100%, 2 to 1,000, 10 to 600 seconds |
| The same flagged line of at least 12 characters from 3 players within 30 seconds | 4 to 256, 2 to 100, 5 to 600 seconds |

The share counts the players online on that server. A raid alerts staff who can view players, at most once per server every 10 minutes. While it lasts, one finding of the raid is escalated and ticketed and the others are counted.

## Watch list

Staff with `voice.watch` add a player for 1 to 72 hours with a reason: `/watchplayer <player> <hours> <reason>`, or Watch in the player window. Each staff member adds at most 20 players a day, and the list holds at most 512 players. The page lists the watched players, and Stop ends a watch early. With the voice scope Watched players, live voice moderation covers only players on the list and those its criteria select (on the list, live text flags, repeated reports, recent mutes, and optionally new accounts).

## Privacy

- With screening on, chat lines are sent to the screening service, and escalations send recent chat to the AI provider; that provider's terms apply. Players of a server screened by a service outside your own network see `live.screening_notice` once per session.
- Staff chat and private messages are never screened. Chat rules do not apply to linked staff.
- Findings are kept with the automod ticket; outcome counts are kept for 365 days.

## Console lines

| Line | Means |
|---|---|
| `Live moderation is limited: <budget> budget at 90%. Only reports are analyzed until <time>.` | escalation budget nearly used |
| `Live moderation paused escalations: budget used up until <time>. Flags are counted, not ticketed.` | escalation budget used up |
| `Live moderation dropped <n> chat lines in the last minute: the queue is full.` | more chat than the panel can check |
| `Live moderation screening is at its daily limit until <time>. Only rules apply.` | screening budget used up |
| `Live moderation reached its daily automod ticket limit (<n>).` | Automod tickets per day reached |
| `Live moderation demoted <type> to flag: agreement fell below 90%.` | an Act outcome lost its readiness |
| `Live moderation demoted <type> to flag: fewer than 50 episodes were decided in the last 30 days.` | an Act outcome has too few decisions left in the window |
