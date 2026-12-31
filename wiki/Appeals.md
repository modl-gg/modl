# Appeals

Players appeal a punishment at `/appeal` on your panel, with the punishment ID from their ban or mute message. Set it up in Panel > Settings > Tickets > Appeals. What the form asks is set per type in Settings > Moderation > Punishment types.

## Settings

| Setting | Default | Does |
|---|---|---|
| Appeal code from the game | on | Players join the server to get a code before they can appeal |
| Unlimited appeals | off | No limit on how often one punishment can be appealed |
| Appeals per punishment | 1 | 1 to 100; every appeal counts, also closed, rejected, and hidden ones. A second appeal always waits until the first is decided |

## Appeal codes

Anyone who sees a punishment ID, for example on a screenshot, could appeal in the name of that player. The code stops that, because only the player sees it.

1. The player fills in the form and presses Submit appeal. The page asks for a code.
2. The player joins the server. A banned player sees the code below the ban message. A muted player gets it in chat, right away when they are online, and is never kicked for it. To prevent spam that happens at most 10 times a day for one punishment; after that the page tells them to rejoin to see it.
3. The player types the code, and the appeal is sent.

- A code works for one punishment, once, and for 15 minutes. Asking again within that time keeps the same code.
- After 5 wrong codes in a day for one punishment, that visitor's network has to wait. The player can still appeal from another network. This limit does not apply behind a reverse proxy on a local or private address while `trust-proxy-headers` is off, because every visitor then shares the proxy's address.
- Codes are not shown in the panel, and modl does not write them to its logs. The Minecraft server or proxy itself can print the kick message of a refused player to its console, with the code in it.
- On an offline-mode server anyone can join with any name, also with a login plugin, because the code is shown before the password. There the code only proves the name.
- The text around the code is `punishments.appeal_code` in the [plugin's messages](Placeholders#other-messages).

Without the code, everyone who knows a punishment ID can appeal it.
