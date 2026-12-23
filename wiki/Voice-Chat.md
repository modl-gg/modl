# Voice Chat

## Voice mutes

Settings > Moderation > Voice chat (view `admin.settings.view`, change `admin.settings.modify`; changes are audited).

| Setting | Default | Meaning |
|---|---|---|
| Enforce voice mutes | On | Mutes whose type covers voice chat also mute the player in voice chat. Off leaves voice chat open, and mute messages name chat only. Every connected server picks up a change at once. |

Which channels a mute covers comes from its punishment type ([Permissions](Permissions#punishment-types)): Chat, Chat and voice (the default), or Voice, plus the Voice option of Chat and Chat and voice mutes (off for Chat, on for Chat and voice), which staff can change when they apply the mute. A change to a type or to this setting reaches players who are online without a reconnect. A mute whose type is deleted, or no longer gives mutes, keeps the channels of the type it was applied under. Mutes that cover different channels run side by side, and when one ends, the others keep muting every channel they cover. A Voice mute applied while Enforce voice mutes is off does not start until the setting is on again, so its time runs only while it mutes. `/iammuted` and the mute message name the channels; the player window shows them next to each mute.
