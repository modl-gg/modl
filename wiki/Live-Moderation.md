# Live Moderation

Live moderation checks chat as it is sent and, when the owner turns it on, voice chat as it is spoken, without waiting for a report. A chat message goes through these steps:

1. **Rules:** your word lists, patterns, and spam checks run on your server before the message is sent.
2. **Screening:** a moderation service gives each line a score for things like harassment or hate.
3. **Escalation:** the AI model of [AI Moderation](AI-Moderation) reads the flagged line with the chat around it and decides whether it breaks your rules.
4. **Ticket or mute:** what's left goes onto an AutoMod ticket for staff. Outcomes that staff almost always agreed with can mute on their own.

Screening and escalation are both optional. With rules alone, a flagged line opens a ticket when its rule has an outcome.

Settings > Moderation > Live moderation, in four tabs: General, Rules, AI, and Actions. You can set everything up while chat and voice are still off. Viewing needs `admin.settings.view`, rules and outcomes need `admin.settings.modify`, and the modes, the voice section, and the connections in the AI tab are owner only. Changes are audited.

## Modes

The mode decides how far live moderation goes. Start with Measure to see how much it would flag, go to Observe once the numbers look right, and use Act only when you trust it.

| Chat mode | Rules block and warn | Findings | Mutes on its own |
|---|---|---|---|
| Off (default) | no | nothing is checked | no |
| Measure | yes | only counted under Health: no tickets, no alerts | no |
| Observe | yes | go onto AutoMod tickets for staff, and alerts are sent | no |
| Act | yes | as Observe | yes, for outcomes set to Act |

| Voice mode | Does |
|---|---|
| Off (default) | voice chat is not listened to |
| Measure | speech is transcribed and checked; only the counts are kept |
| Observe | flagged speech is saved as a clip on an AutoMod ticket for staff to review |

There is no Act for voice: live voice never punishes on its own ([Live voice](#live-voice)).

Chat logging must be on (`logging.chat` in `config.yml`); the chat modes other than Off are unavailable while no server logs chat. Live moderation checks the logged chat lines, which reach the panel in batches every 3 seconds.

## What each setting does

### General

| Setting | What it does |
|---|---|
| Chat, Voice | the [mode](#modes) of each. Chat needs a connected server that logs chat, voice needs a [transcription provider](Transcription) |
| Players | with voice on: transcribe only watched players, or everyone |
| Watch list, live text flags, repeated reports, recently muted, new accounts | who counts as a watched player ([Live voice](#live-voice)) |
| Health | how much was checked, dropped, and ticketed, and the estimated use and cost per day |
| Watched players | the current [watch list](#watch-list); Stop ends a watch early |

### Rules

| Setting | What it does |
|---|---|
| Word lists | words that trigger an action, matched as a whole word, anywhere, at the start, or at the end of a word |
| Patterns | regular expressions, for what a word list can't catch |
| Allowed words, Allowed link hosts | exceptions that never trigger a rule, such as a harmless word or your own website |
| Spam checks | ready-made checks, each with its own Action, Limit, and Window (Limit 6 and Window 5 seconds means 6 messages within 5 seconds) |
| Action | Flag, Warn, Block, or Off ([Chat rules](#chat-rules)) |
| Outcome | the AI punishment type the finding is filed under. With None, a flag is only counted unless escalation is on |
| Try a line | runs a line through the rules on the page, saved or not. It checks one line alone, so message rate and repeats never match |

### AI

| Setting | What it does |
|---|---|
| Screening: Provider | the service that scores chat: Off, OpenAI moderation, the AI moderation model, or a guard model you run or rent |
| Screening: Window | how long chat is collected before it's sent, so fewer requests are needed |
| Harassment, Hate, and the other categories | the score a line needs to be flagged. Lower catches more, and also more harmless lines |
| Chat lines per day, Tokens per day, Concurrent calls | the most that is sent for screening |
| Escalate to the live model | lets the AI model judge flagged lines before they reach staff |
| Live model | which model does that. It uses the provider and key of [AI Moderation](AI-Moderation), so connect that first |
| Price per million tokens | only for the cost estimate under Health |
| Calls per hour and day, Tokens per day, Concurrent calls | the most that escalation uses |
| Cooldown per player | the pause between two escalations of the same player |
| Context lines, Context window | how much of the chat around the flagged line the model gets to read |

### Actions

| Setting | What it does |
|---|---|
| Outcomes: Action | Flag opens a ticket. Act mutes at once and still opens a ticket, while the chat mode is Act |
| Mute length | the longest mute an Act outcome gives |
| Agreement | how often staff agreed with this outcome. Act unlocks once it's high enough ([Outcomes](#outcomes)) |
| Alert on self-harm, Alert on threats | tells online staff right away |
| Send AutoMod tickets to webhooks | sends a summary every 10 minutes |
| Open tickets without escalation, Screening score | with OpenAI moderation: a score this high opens a ticket even without escalation |
| AutoMod tickets per day | after this many new tickets, findings are only counted |
| Raid detection | when many players are flagged or repeat the same line, staff get one alert instead of a pile of tickets ([Raids](#raids)) |

## Chat rules

Rules run on the server that runs the core (the proxy on a network) before the message is delivered, for every player except linked staff. They also cover private messages sent with the commands of `live_moderation.private_message_commands` in `config.yml` ([Plugin Files](Plugin-Files#configyml)), replies such as `/r` included; private messages are never sent to screening, a Flag on one is not counted, and their text is shown as `[REDACTED]` in command logs.

| Action | Player sees |
|---|---|
| Block | the message is not sent; `live.blocked` |
| Warn | the message is sent; `live.warned` |
| Flag | nothing; the line counts toward an episode for its outcome |
| Off | the rule is ignored |

Block and Warn count as a flag too, so staff also see those lines on AutoMod tickets.

| Rule | Limit |
|---|---|
| Word lists, each with a match (whole word, anywhere, word start, or word end), an action, and an outcome | 20 lists, 1,000 terms of 64 characters in all |
| Allowed words, never matched | 1,000 terms of 64 characters, apart from the word lists |
| Patterns (RE2 regular expressions), each with an action and an outcome | 50 patterns of 256 characters; at most 3 may have no text of 2 or more characters that every match contains; very large ones (long repeats such as `{1,200}`) are refused |
| Spam checks: message rate, repeated and similar messages, capital letters, links outside the allowed hosts, IP addresses, and new accounts | each with an action and the values of the table below |
| Allowed link hosts | 200 hosts |

| Spam check | Values (range) |
|---|---|
| Message rate | messages (2 to 30) within a window (1 to 60 seconds) |
| Repeated messages, similar messages | repeats (2 to 6) within a window (1 to 3,600 seconds) |
| Capital letters | share of capitals (50 to 100%) |
| Links, IP addresses | none |
| New accounts | account age under (1 to 720 hours); when another rule hits a line of a player first seen within that time (the earliest join, name, or address modl knows, imported history included), the new-account action applies too and the strongest action wins |

Matching ignores case, accents, and common letter swaps (`h3ll0` matches `hello`). Test (10 per minute) runs a line through the rules on the page, without saving. When another plugin changes a message after modl checked it, a prefix or suffix keeps its rule hits; otherwise only the hits that still match the delivered text are kept, never those for message rate or repeats.

## Screening and escalation

| Step | Sends | Set up |
|---|---|---|
| Screening | each logged chat line, with no player names, in batches the provider accepts | the screening connection on the same page (owner only): a moderation API, the AI moderation model, or a guard model; thresholds per category of the connected kind (default 80%) and the window (10 seconds, 5 to 30) |
| Escalation | the flagged line and the server's recent chat (20 lines, 120 seconds by default), players named by handles | the AI connection of [AI Moderation](AI-Moderation) and a live model, chosen by the owner on the same page; off by default. With the model's token prices entered, the page shows the cost per day |

The AI moderation model uses the provider and key of [AI Moderation](AI-Moderation), with a model you pick just for screening. Every chat line goes through it, so pick a cheap, fast one. When you change the AI provider, pick the screening model again.

A guard model or AI provider outside your own network needs the box I understand, which confirms that chat is sent to it; screening stays off until the owner has confirmed it.

These limits are under Advanced in the AI tab.

| Screening limit (default) | Range |
|---|---|
| 500,000 chat lines per day | 1 to 100,000,000 |
| 5,000,000 tokens per day | 1 to 1,000,000,000 |
| 2 requests at a time | 1 to 16 |

| Escalation limit (default) | Range |
|---|---|
| 200 calls per hour | 1 to 100,000 |
| 2,000 calls per day | 1 to 1,000,000 |
| 1,000,000 tokens per day | 1 to 1,000,000,000 |
| 1 call at a time | 1 to 8 |
| 300 seconds between escalations of one player | 0 to 86,400 |

Hourly limits start again on the full hour, daily limits (new AutoMod tickets included) at 00:00 UTC. Every request counts as a call, retries included, and tokens are counted as the provider reports them. The output token limit of the AI connection also applies to the live model.

Findings of one server are escalated together, up to 5 in one call. Report analysis goes first: an escalation waits for the reports being analyzed when it starts, at most about 2 minutes. A finding the model did not answer can be escalated again after 60 seconds. As a budget fills, live moderation steps down: at 70% only severe signals are escalated, at 90% only reports are analyzed, and at 100% escalation pauses until the window ends and flags are only counted. Reports keep their own budget.

## Outcomes

Each AI punishment type of [AI Moderation](AI-Moderation) gets a row: Flag (a ticket for staff, the default) or Act (a mute of 5 to 60 minutes, chat only). Act can be chosen only after staff decided at least 50 episodes of that outcome in the last 30 days and almost always agreed: the Wilson lower bound of the agreement must be at least 90% (at 50 episodes, every one; at 100, at least 96). An Act outcome mutes only when the model is confident and quotes the player's own chat, and not when the player was already punished after that message or is still serving a mute; the finding then waits for staff. The decided and agreed counts show on the row, with the flags of the last 24 hours that were not ticketed.

A change to the rules, the screening connection or its thresholds, the window, the live model or its address, or the AI punishment types and their descriptions starts the count again. An Act outcome then stops muting and goes back to Flag at the next staff decision, as does one that falls below the bar, with a console line and an audit entry; set Act again once it is ready.

- Self-harm and threats send an alert to staff with `ticket.view.all` (in game, and to the webhook when AutoMod tickets go there), at most once per player per hour for each of the two, across chat and voice, with the player name and the server only. The first such finding in that hour is handled and alerted even within the [seconds between escalations](#screening-and-escalation) of the player's last finding.
- AutoMod tickets per day (under Advanced): 50 (1 to 1,000) new tickets. Beyond it, new findings are counted, not ticketed.
- Open tickets without escalation: a moderation API score at or above the set value (default 97%) opens a ticket even while escalation is off or paused. Not offered for a guard model or the AI moderation model, whose scores never open a ticket without escalation.
- Send AutoMod tickets to webhooks: off by default; when on, a summary of the episodes is sent every 10 minutes.

## AutoMod tickets

Each player has one open AutoMod ticket per outcome, a chat ticket (a player ticket for voice findings) named `AutoMod: <player>` that only staff can open. It closes when its last open episode is applied or its mute confirmed, or after 14 days without a new finding; dismissing leaves it open. Every finding is an episode on it, with the chat lines or the quoted speech, the model's reason, and the suggested outcome. Clicking quoted speech opens its clip. Staff with `ticket.close.all` and the type's `punishment.apply.<ordinal>` Apply an episode, which issues the punishment; Dismiss needs `ticket.reply.all`. Apply is offered only on an episode the model suggested a punishment for. On an episode that already muted, Apply confirms the mute (`ticket.close.all` and `punishment.modify`) and Dismiss pardons it (`punishment.modify.pardon`); after the ticket closes, confirming or pardoning that mute from the punishment still decides the episode. Applying counts as agreed, dismissing as disagreed, and so does closing the ticket with episodes left undecided. An episode left alone until its ticket closes after 14 days is not reviewed and does not count, except one that muted, which waits for its confirm or pardon. A ticket holds 50 episodes; later ones are counted on the ticket, except one that mutes. No in-game report alert is sent for AutoMod tickets.

## Raids

These values are under Advanced in the Actions tab.

| Signal (default) | Range |
|---|---|
| Flagged players: 5% of online players, at least 5, within 60 seconds | 1 to 100%, 2 to 1,000, 10 to 600 seconds |
| The same flagged line of at least 12 characters from 3 players within 30 seconds | 4 to 256, 2 to 100, 5 to 600 seconds |

The share counts the players online on that server. A raid alerts staff who can view players, at most once per server every 10 minutes. While it lasts, up to 3 findings from the raid's players or its repeated lines are escalated, one after the other, until one is ticketed; the others are counted. Players flagged while the share is still met join the raid, and so does a line that meets the repeated-line signal, with its players, without a new alert. Severe findings, priority alerts, and players outside the raid are handled as usual. Switching chat moderation to Off or Measure ends the raid.

## Live voice

Live voice needs a [transcription provider](Transcription) and a supported voice chat plugin ([Voice Chat](Voice-Chat)); it does not need voice evidence. Turning it on the first time needs the box that confirms your players are told voice chat is transcribed live.

1. The server where the player talks buffers their speech and sends it in segments of 10 to 30 seconds; when the player leaves, the rest is sent. Only players who were shown the processing notice and are not exempt or muted are heard.
2. The panel transcribes each segment and checks the text with the word lists and patterns of [Chat rules](#chat-rules) (Block, Warn, and Flag all count as a flag) and, when it is connected, with the screening service.
3. In Observe, a flagged segment is kept as a voice clip and becomes an episode on an AutoMod ticket of type player. A flagged segment that comes within the [seconds between escalations](#screening-and-escalation) of the player's last finding, is no more severe, and is not due a self-harm or threat alert is only written to the voice log, without a clip. A clip is removed when its finding ends without an episode; the voice log keeps the text. When a clip cannot be saved, for example because the storage is full, the flag is counted instead and self-harm and threat alerts are still sent. The voice log also keeps the text of the segment right before and right after a flagged one. Every other segment is dropped after the check and is never written to disk or storage.

| Players | Who is transcribed |
|---|---|
| Watched players (default) | up to 512 online players who meet one of the conditions below |
| Everyone | every speaker; offered only with a transcription provider on a local or private address. When transcription falls more than 30 seconds behind, only watched players are transcribed until it has kept up for 5 minutes |

| Condition | Who is watched |
|---|---|
| Players on the watch list (on) | the [watch list](#watch-list) |
| Players with live text flags (on) | players with a live chat finding in the last hour |
| Players with repeated reports (on) | players reported by at least 2 players in the last 24 hours |
| Recently muted players (on) | players whose mute ended in the last 7 days |
| New accounts (off) | players first seen in the last hour |

Changes reach the servers within 10 seconds. Live transcription has its own limits (30 audio minutes per hour, 300 per day, and 1 at a time by default, [Transcription](Transcription#limits-and-billing)); past them, segments are dropped and counted. The page shows the share of the received speech that was transcribed, the segments dropped in the last hour, and the transcribed minutes a day at the current use.

When voice evidence is on and Speakers in staff captures includes the players they talk to, a flagged segment also saves a clip of that conversation to the ticket.

A microphone that transmits without a pause for a minute is counted as an open microphone, at most once every 5 minutes per player. It never opens a ticket.

The Voice log in the player window's Voice tab (`staff.voicelogs` and the player view rule) lists the flagged speech with the segment before and after it, and the open microphones. Entries are kept 7 days by default ([Database and Storage](Database-and-Storage#retention)).

## Watch list

Staff with `voice.watch` add a player for 1 to 72 hours with a reason: `/watchplayer <player> <hours> <reason>`, or Watch voice chat in the player window's Voice tab, which is shown while live voice is on. Each staff member adds at most 20 players a day (from 00:00 UTC), and the list holds at most 512 players. The page lists the watched players, and Stop ends a watch early.

## Privacy

- With screening on, chat lines are sent to the screening service, and escalations send recent chat to the AI provider; that provider's terms apply. While the screening service or, with escalation on, the AI provider is outside your own network, players see `live.screening_notice` once per session, when they join or when it is turned on while they are online. It says that chat is sent to a moderation service and links the public page Moderation data (`/privacy/moderation`).
- With live voice on, the speech of the transcribed players is sent to the transcription provider, and its text to the screening service and, when flagged, to the AI provider. Players are told in chat once per session before anything is heard, and the public page Moderation data says so.
- Staff chat and private messages are never screened. Chat rules do not apply to linked staff.
- Findings are kept with the AutoMod ticket; outcome counts are kept for 365 days.

## Console lines

| Line | Means |
|---|---|
| `Live moderation is limited: <budget> budget at 90%. Only reports are analyzed until <time>.` | escalation budget nearly used |
| `Live moderation paused escalations: budget used up until <time>. Flags are counted, not ticketed.` | escalation budget used up |
| `Live moderation dropped <n> chat lines in the last minute: the queue is full.` | more chat than the panel can check; printed once until a minute passes without drops |
| `Live moderation screening is at its daily limit until <time>. Only rules apply.` | screening budget used up |
| `Live voice moderation fell back to watched players: transcription is behind.` | the local transcription server cannot keep up with every speaker; printed at most once a day |
| `Live moderation reached its daily AutoMod ticket limit (<n>).` | AutoMod tickets per day reached |
| `Live moderation demoted <type> to flag: agreement fell below 90%.` | an Act outcome lost its readiness |
| `Live moderation demoted <type> to flag: fewer than 50 episodes were decided in the last 30 days with the current rules and models.` | an Act outcome has too few decisions left in the window, or its rules or models changed |
| `Could not use the live moderation chat rules from the panel: <problems>. Chat keeps the rules it had until the rules are saved again or modl is updated.` | the plugin cannot read these rules, usually because plugin and panel are on different versions; update both to the same version, or save the rules again |
