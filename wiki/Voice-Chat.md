# Voice Chat

modl mutes players in voice chat with the same mutes that cover chat. It works with these voice chat plugins:

| Plugin | Paper and Folia | Velocity | BungeeCord | Fabric, NeoForge, and Forge |
|---|---|---|---|---|
| Simple Voice Chat 2.6 or newer | Mutes | Relays only | Relays only | Mutes |
| Plasmo Voice 2.1 or newer | Mutes | Mutes | Mutes | Mutes |

Nothing needs configuring: modl hooks into the plugin it finds at start and when the plugin is enabled later, and prints one line per plugin:

```text
Voice chat integration: Simple Voice Chat 2.6.27 (mutes)
```

Settings > General > Minecraft servers shows the voice chat plugin of each connected server, and Settings > System > Status lists them under Voice chat.

## Voice mutes

Settings > Moderation > Voice chat (view `admin.settings.view`, change `admin.settings.modify`; changes are audited).

| Setting | Default | Meaning |
|---|---|---|
| Enforce voice mutes | On | Mutes whose type covers voice chat also mute the player in voice chat. Off leaves voice chat open, and mute messages name chat only. Every connected server picks up a change at once. |

Which channels a mute covers comes from its punishment type ([Permissions](Permissions#punishment-types)): Chat, Chat and voice (the default), or Voice, plus the Voice option of Chat and Chat and voice mutes (off for Chat, on for Chat and voice), which staff can change when they apply the mute. A change to a type or to this setting reaches players who are online without a reconnect. A mute whose type is deleted, or no longer gives mutes, keeps the channels of the type it was applied under. Mutes that cover different channels run side by side, and when one ends, the others keep muting every channel they cover. A Voice mute applied while Enforce voice mutes is off does not start until the setting is on again, so its time runs only while it mutes. `/iammuted` and the mute message name the channels; the player window shows them next to each mute.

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

Backend servers keep the last list of voice mutes, with each mute's end, until the connection returns. A player who joins a backend server while it is disconnected is muted in voice chat there only once it reconnects.

### Console lines

| Line | Meaning |
|---|---|
| `Voice chat integration: <plugin> <version> (mutes)` | modl mutes players in that plugin's voice chat on this server. |
| `Voice chat integration failed: <plugin> <version> is not supported (<reason>).` | modl cannot drive this version of the plugin. Update modl or the voice chat plugin. Voice mutes are not enforced on this server until then. |
