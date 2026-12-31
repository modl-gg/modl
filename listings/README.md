# Marketplace listings

The text of modl's pages on plugin marketplaces. Edit here first, then paste into each site, so every page says the same thing.

| File | Format | Paste into |
|---|---|---|
| `summary.txt` | plain text | The short summary or tag line field of every site (line 1, at most 100 characters), and the Modrinth summary (line 2, at most 256 characters) |
| `description.md` | Markdown | Modrinth, Hangar (PaperMC), GitHub release notes intro |
| `description.bbcode` | BBCode | SpigotMC, BuiltByBit, Polymart |

Images live in `images/` and are linked from the descriptions as `https://raw.githubusercontent.com/modl-gg/modl/main/listings/images/<file>`, so marketplace pages keep working after `cdn.modl.gg` is gone. Never rename or delete a file there: published pages link it. Add a new file instead, and keep GIFs around 3 MB. The replay is the exception, because a moving 3D view does not fit a small GIF: `replay-duel.webp` (about 3.5 MB) is used where WebP renders (README, `description.md`) and `replay-duel.gif` (about 6.6 MB) in the BBCode description. `npm run listing-replay` in `testing/` (three takes, or `-- --takes <n>`) records a sword fight between two bots as `replay-duel-1.gif`, `replay-duel-1.webp`, and so on in a new folder under `testing/reports/review/replay-gif/`. It needs `ffmpeg` and `img2webp` on this machine. Pick one, and add it here under a new name. `panel-replay.gif` and `panel-replay.webp` are the old recording, kept because published pages still link them.

`description.md` and `description.bbcode` carry the same content. Change both in the same commit, and check them against the wiki when a feature, a requirement, or a supported platform changes.

## Files on a listing

Each marketplace has one modl project, and every release uploads all of its Minecraft files to it, each tagged with its own loaders and Minecraft versions:

| File | Loaders | Minecraft |
|---|---|---|
| `modl-<v>.jar` | Paper, Folia, Spigot, Velocity, BungeeCord | 1.8.8 to latest |
| `modl-fabric-<v>.jar` | Fabric | the versions of `minecraft/mods/fabric/targets.json` |
| `modl-neoforge-<v>.jar` | NeoForge | the versions of `minecraft/mods/neoforge/targets.json` |
| `modl-forge-<v>.jar` | Forge | the versions of `minecraft/mods/forge/targets.json` |

Sites that take only plugins (SpigotMC, Hangar) get `modl-<v>.jar`.
