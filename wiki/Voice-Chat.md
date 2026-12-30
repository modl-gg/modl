# Voice Chat

modl mutes players in voice chat with the same mutes that cover chat. It works with these voice chat plugins:

| Plugin | Paper and Folia | Velocity | BungeeCord | Fabric, NeoForge, and Forge |
|---|---|---|---|---|
| Simple Voice Chat 2.6 or newer | Mutes | Relays only | Relays only | Mutes |
| Plasmo Voice 2.1 or newer | Mutes | Mutes | Mutes | Mutes |

Nothing needs configuring: modl hooks into the plugin it finds at start and when the plugin is enabled later, and prints one line per plugin:

```text
Voice chat integration: Simple Voice Chat 2.6.27 (mutes, evidence)
```

`evidence` appears on servers that can save voice clips: Paper, Folia, and mod servers, not proxies.

Settings > General > Minecraft servers shows the voice chat plugin of each connected server, and Settings > System > Status lists them under Voice chat.

## Voice mutes

Settings > Moderation > Voice chat (view `admin.settings.view`, change `admin.settings.modify`; changes are audited).

| Setting | Default | Meaning |
|---|---|---|
| Enforce voice mutes | On | Mutes whose type covers voice chat also mute the player in voice chat. Off leaves voice chat open, and mute messages name chat only. Every connected server picks up a change at once. |

Which channels a mute covers comes from its punishment type ([Permissions](Permissions#punishment-types)): Chat, Chat and voice (the default), or Voice, plus the Voice option of Chat and Chat and voice mutes (off for Chat, on for Chat and voice), which staff can change when they apply the mute. Each mute keeps the Voice option it was applied with, so switching a type between Chat and Chat and voice changes only the mutes applied after it. Switching a type to or from Voice, and changing this setting, reach players who are online without a reconnect. A mute whose type is deleted, or no longer gives mutes, keeps the channels of the type it was applied under. Mutes that cover different channels run side by side, and when one ends, the others keep muting every channel they cover. A Voice mute applied while Enforce voice mutes is off does not start until the setting is on again, so its time runs only while it mutes. `/iammuted` and the mute message name the channels; the player window shows them next to each mute.

### Where mutes are enforced

| Setup | Simple Voice Chat | Plasmo Voice |
|---|---|---|
| Single server (Paper, Folia, or a mod server) | On the server | On the server |
| Proxy network | On each backend server, from the list of muted players the panel sends it | On the proxy and on each backend server |

On a proxy network each backend server learns only the voice mutes of the players who are on it; a player who switches servers stays muted on the next one. Install modl on every backend server that runs Simple Voice Chat ([Proxy Network](Proxy-Network#voice-chat)).

### What a muted player sees

| Plugin | Shown to the player |
|---|---|
| Simple Voice Chat 2.7 or newer | The muted microphone icon |
| Simple Voice Chat 2.6 | `You are muted in voice chat` in the action bar, at most every 30 seconds, with the time left |
| Plasmo Voice | The server-muted icon, and the action bar line while they talk |

Plasmo Voice's own `/vmute` keeps working beside modl's mutes.

### When the panel cannot be reached

Backend servers keep the last list of voice mutes, with each mute's end, until the connection returns, and each mute still ends on time. A player who joins a backend server while it is disconnected is muted in voice chat there only once it reconnects.

### Console lines

| Line | Meaning |
|---|---|
| `Voice chat integration: <plugin> <version> (mutes)` | modl mutes players in that plugin's voice chat on this server. With `, evidence`, it can also save voice clips there ([Evidence](#evidence)). |
| `Voice chat integration failed: <plugin> <version> is not supported (<reason>).` | modl cannot drive this version of the plugin. Update modl or the voice chat plugin. Voice mutes are not enforced on this server until then. |
| `Plasmo Voice encryption is unavailable; voice evidence is off on this server.` | Plasmo Voice offers no encryption to modl. Voice mutes still work; update Plasmo Voice to save clips on this server. |

## Evidence

Settings > Moderation > Voice chat > Voice evidence. Turning it on, the speakers, the buffer window, and the privacy contact are owner only; the memory budget and the clip length need `admin.settings.modify`. Turning it on the first time needs the box that confirms your players are told voice chat is recorded. Every change is audited.

| Setting | Default | Range | Meaning |
|---|---|---|---|
| Save voice clips with reports | Off | | A player report saves a clip of what the reporter could hear: the reported player while the reporter heard them, the reporter, and the other players the reporter heard. |
| Buffer every player | On | | Keep the buffer window for every speaker. Off buffers only reported players (from their report until they leave that server) and players a staff member targets with `/target`. |
| Buffer window | 120 seconds | 30 to 300 | How far back a clip can reach. When the reporter last heard the player longer ago than the clip length, the clip ends with those words. |
| Memory budget | 32 MB | 8 to 512 | Voice's share of the evidence memory it shares with replays. |
| Clip length | 60 seconds | 15 to the buffer window | The longest clip a report saves. |
| Speakers in staff captures | The captured player and the players they talk to | | Or the captured player only. Player reports always save what the reporter could hear. |
| Most other speakers per clip | 8 | 1 to 14 | The other speakers a clip can hold beside the reported player and the reporter. |
| Privacy contact | empty | 256 characters | Shown on the public page Moderation data (`/privacy/moderation`). |

A clip is a `.modlvoice` file (a stored ZIP of the manifest and one Ogg Opus track per speaker). The server checks every upload before it accepts it. It refuses with `VOICE_FILE_INVALID` a file that is damaged, compressed, of another player, captured for another reason than its upload names, or holding reporter tracks of more than one player or outside a report, and with `VOICE_TARGET_EXEMPT` a clip of a player exempt from voice recording. Before a clip is stored, it removes the tracks of exempt players, every other speaker of a staff capture while Speakers in staff captures is the captured player only, and, when the clip holds more other speakers than Most other speakers per clip, the quietest of them. A server behind a proxy uploads only clips the core asked it for. A report lists its clips under Voice evidence, with a spinner until the upload completes; the ticket list filters by Media (Replay, Voice clip).

### Reports

While voice evidence is on, the report menu's confirm step shows Attach Voice when the reporter heard the reported player within the buffer window and has voice reports left this hour; clicking it marks the report to save a clip of what the reporter heard. With Plasmo Voice, everyone the server sent the voice to counts as having heard it, groups included. On a proxy network the core asks the servers both players were on whether the reporter heard the reported player there, and the clip comes from the servers the reported player was on within the buffer window (the 4 most recent, the most a ticket holds), so it still works after they switched servers or left. A reported player who quit is still captured from the buffer window.

| Rule | Value |
|---|---|
| Voice reports per reporter | 5 per hour; a report whose clip could not be saved does not count |
| Reuse | A second report by the same reporter of speech an earlier clip already holds, within the buffer window, attaches that clip instead of saving a new one, also while the earlier clip is still uploading. Another reporter gets a clip of what they heard themselves |
| Wait for the clip | The ticket is created once the replay and the clip are ready, or after 20 seconds; a replay or clip that arrives later is attached to the ticket when it uploads |
| Files | Written to `plugins/modl/voice/` (`config/modl/voice/` on mods), owner-only, and deleted after every upload |
| Memory | The memory budget is shared with replays; together they never take more than a quarter of the server's heap. When voice's share is full, the longest buffers give up their oldest speech to whoever talks next, and the buffers of players who left are the first dropped. A clip makes room the same way, never from the speech it saves; when that is not enough it leaves out the quietest other speakers, and is refused only when the reported player and the reporter alone do not fit |

### Staff captures

| Command | Result |
|---|---|
| `/voiceclip status <player>` | Whether the player's voice is buffered |
| `/voiceclip capture <player> <reason>` | Saves the player's recent voice to a new player ticket tagged `voice` (players only) |
| `/voiceclip attach <ticket> <player> <reason>` | Saves it to an existing ticket (also from the console) |

All three need `voice.capture` and the player view rule. When nothing was saved, `/voiceclip` answers with the reason. Captures are limited to 10 per staff member per hour and audited with their reason when they start; `attach` needs a ticket that reports the captured player. They save the captured player and, when Speakers in staff captures includes them, the players they talk to.

### Privacy

| Rule | Meaning |
|---|---|
| Live transcription | While [live voice moderation](Live-Moderation#live-voice) is on, the speech of the watched players (or everyone, when the owner chose that) is transcribed as they speak, also while voice evidence is off. Of speech that is not flagged, only the text of what the player said right before and after a flagged moment is kept, in the voice log; everything else is never stored |
| Notice first | A player is buffered only after they were shown the processing notice in chat, once per session, after they connect to voice chat |
| Exemptions | Players with the server permission `modl.voice.exempt` (Paper and Folia) or Exempt from voice recording (player window, every server) are never buffered. While voice evidence or live voice is on, each server checks about a second after a join and every 60 seconds, and repeats a failed check within a minute; until it knows, it buffers nobody it has not checked |
| Live moderation | A clip saved by a live moderation flag holds the flagged player and, when Speakers in staff captures includes them, the players they talk to |
| Encryption | Plasmo Voice encrypts voice packets; modl decrypts them only when it saves a clip. Without Plasmo Voice's encryption, voice evidence is off on that server |

## Listening

Listen on a ticket opens the clip: one lane per speaker on a shared timeline, the reported player first. Clicking a speaker mutes that lane, the headphones next to it play only that speaker, and the speed control plays the clip at 0.5 to 2 times. The clip plays in the browser without decoding, so it needs a browser that plays Ogg Opus. Opening, downloading, or reading a transcript is recorded once per staff member, clip, and kind every 10 minutes and listed under Access.

| Action | Needs |
|---|---|
| Listen, download the clip file, the clip with its provenance (ZIP), mixed audio (WAV), or one speaker's track | `voice.listen` and the player view rule |
| Share link | `voice.share` and the player view rule |
| Keep clip, release clip | owner |
| Delete clip | `punishment.modify` |

Keep, release, and delete take a reason and are audited. Only a fully uploaded clip can be kept. A kept clip cannot be deleted, by staff or by retention, and is never reduced until it is released.

## Sharing

A share link plays only the reported player's track and transcript, logged out, at `/voice/<token>`. Links expire after 1, 7, or 30 days (never is not offered for voice), at most 25 are open per clip, and an open link keeps the clip from retention until it is revoked or expires. Expired, revoked, and unknown links all answer 404 `VOICE_SHARE_NOT_FOUND`. A shared file can be fetched 30 times per 10 minutes per network, and one staff account can create 30 share links of any kind per hour. Clip files are served only through the panel and share links; on S3 the `modl_instance/voice/` prefix must not be public-read ([Database and Storage](Database-and-Storage#s3-compatible-storage)).

## Player voice data

Voice data in the player window's Voice tab is owner only, and every action takes a reason:

| Action | Result |
|---|---|
| Export voice data | A ZIP of the player's own tracks and transcripts from every clip, with `index.json` listing each clip, the clips the player reported, and any that could not be read, and `live-voice.json` with the voice log and the watch list entry when there are any, valid for 10 minutes. |
| Delete voice data | Deletes the clips of the player, removes the player's track and name from other clips, keeps kept clips, reports clips it could not rewrite, and deletes the player's voice log and watch list entry. |
| Exempt from voice recording | The player's voice is no longer buffered. The server refuses new clips of the player with `VOICE_TARGET_EXEMPT` and removes the player's track from new clips of others. |

## Retention

Voice clips are kept 10 days (1 to 365) and voice activity logs 7 days (1 to 90), Settings > System > Data retention ([Database and Storage](Database-and-Storage#retention)). A clip past its period that an open ticket, a punishment in force, or an open share link still needs is reduced to the reported player's track. An upload that never finished or was refused is removed after a day, also while a ticket or punishment holds it. When the total storage limit is full and a server uploads a new clip, the oldest clips nothing holds are removed to make room and the console prints:

```log
Voice clips are being removed early: storage is full (9.8 GB of 10.0 GB).
```

Raise the total storage limit (Settings > System > Storage) or shorten the clip period.

## Legal duties

Many Minecraft players are children, and a voice recording is personal data, so check your local law before you turn on evidence, transcription, or live voice. This is a checklist, not legal advice.

| Duty | In modl |
|---|---|
| Tell players before you record | The processing notice comes on its own; also put it in your server rules, and set the privacy contact shown on `/privacy/moderation` |
| Get consent where the law asks for it, such as US states that need every speaker's consent, and a parent's for children (COPPA, GDPR Article 8) | modl collects no consent. Exempt the groups you have none for with `modl.voice.exempt` or Exempt from voice recording |
| Assess the risk first (GDPR Article 35, the UK Children's Code) | Yours to write; keep Buffer every player off when buffering reported players is enough |
| Keep voice no longer than needed | [Retention](#retention) |
| Answer requests to see or delete data | [Player voice data](#player-voice-data) |

- The sound of a clip comes from the player's own client, so a modified client can play a recording or a synthetic voice. Weigh a clip with the rest of the report.
- A heap dump of a server that buffers voice contains that speech; delete heap dumps you no longer need.
