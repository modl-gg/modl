# modl testing harness

End-to-end harness for modl. It boots real Minecraft servers in Docker with the plugin built from the modl repository, drives them with Mineflayer bots, talks to the panel API, and runs scenarios that report pass or fail with evidence. The same functions are available as a CLI and as the `modl-minecraft` MCP server.

## Cheat sheet

Run the smallest thing that can prove your change. The commands with `./gradlew` run in the repository root, the others in `testing/`.

| You changed | Run |
|---|---|
| Backend code | `nice ./gradlew :backend:test --tests '*<Class>Test' -Pmodl.skipPanel=true -Pmodl.skipMods=true` |
| SQL or a migration | the same, plus the contract tests on the other databases with `:backend:sqlTestMysql`, `:backend:sqlTestMariadb`, and `:backend:sqlTestPostgresql` (needs Docker, takes `--tests` too) |
| Plugin code | `nice ./gradlew :minecraft:core:test --tests '*<Class>Test' -Pmodl.skipPanel=true -Pmodl.skipMods=true` |
| Code the mods share | the `check` of the oldest and newest adapter of each loader; the pull request runs all of them |
| Panel code | in `panel/`: `npm run typecheck`, `npm run lint:fast`, and the test file next to the change; then `npm run shots -- --only <screen>` and `npm run flows -- --only <flow>` |
| The harness | `npm run typecheck`, `npm run lint:fast`, and `node --import tsx --test <file>` |
| Behavior on a real server | `./gradlew dist`, then `npm run scenario -- <name> --up <topology> --down` (`npm run cli -- list` shows the names and where they run) |

When something fails:

1. Read the report and the server log before running anything again.
2. Fix it, then run only that scenario or test: `npm run scenario -- <name> ...`, or `npm run cli -- matrix --tier <tier> --failed` after a matrix.
3. Have a second agent try to prove the fix wrong and name other tests it could break. Run only those.

Before a release, do one full run: `npm run cli -- matrix --tier all`, then `--tier load`, then the `--update-fixture` scenarios by hand, because no tier runs them. After that, `--failed` runs only what is left.

A new panel feature gets a flow in `src/shots/flows/flows-<area>.ts`. Text that differs on every screenshot run goes into `STABLE_TEXT` in `src/shots/screens.ts`; never hide it.

What costs time for nothing:

- A Mac under load: `--plan` assumes a free machine, and a busy one took 3 to 5 times as long. Timeouts, bots that do not switch servers, and `Dropping voice chat packets!` usually come from load, so run that one scenario again when it is calm before you look for a bug.
- Editing files or rebuilding `dist` during a matrix run: its results stop counting.
- Editing the server install code (`INSTALL_PROCEDURE_SOURCES` in `src/lib/server/server-installs.ts`): every server is installed again. Put such edits together.
- Running the screenshots again right after a pass, or after a change that cannot reach the panel.
- Update scenarios leave test keys in `build/`. Run `./gradlew dist` again before you test or ship anything else.

## Requirements

- Docker with Compose v2.24 or newer (the harness only binds `127.0.0.1`).
- Node 24 or newer.
- The harness lives in the modl repository's `testing/` folder and builds against that checkout (set `MODL_REPO_ROOT` to use another checkout).
- The product jars: run `./gradlew dist` in the repository. This writes `dist/modl-<version>.jar`, `dist/modl-server-<version>.jar`, `dist/modl-embedded-<version>.zip`, and the mod jars `dist/modl-fabric-<version>.jar`, `dist/modl-neoforge-<version>.jar`, and `dist/modl-forge-<version>.jar`, which only the lines of that loader need, for the version in the repository's `gradle.properties`; the harness uses exactly those files and stops with an error when one it needs is missing. Point `MODL_TEST_PLUGIN_JAR`, `MODL_TEST_SERVER_JAR`, or `MODL_TEST_EMBEDDED_ARCHIVE` at other files to override; the server jar's folder is bind-mounted into the modl server container, so keep overrides in a folder Docker shares (the repository is; on macOS `/private/tmp` is not, and the container then exits with `Invalid or corrupt jarfile`). The plugin jar does not contain the built-in panel: every server that hosts it gets the archive as a drop-in in `plugins/modl/server/` (unreleased builds have no GitHub release to download from), and with `--update-fixture` the plugin downloads the base test release from the release mirror instead.
- Internet on first use: Paper, Velocity, BungeeCord, PacketEvents, the Fabric, NeoForge, and Forge installers, Proxy-Compatible-Forge, and ViaProxy are downloaded into `.cache/` and verified against pinned sha256 values; Paper (and each Fabric, NeoForge, or Forge server) is pre-patched or installed once in a throwaway container into `.cache/server-installs/<name>-<digest>/`, where the digest covers the install code (`src/lib/server/server-installs.ts`; installs of an older digest are removed unless a running container mounts them, and not at all while Docker does not answer), which every server then mounts read-only (Paperclip only checks the files' SHA-256 there).
- Outbound HTTPS from the containers to Maven Central (`repo1.maven.org`): the plugin downloads its runtime libraries into `plugins/modl/lib/` on every server, and the first boot of a fresh server folder that hosts the built-in panel installs the panel from `plugins/modl/server/modl-embedded-<version>.zip` and downloads the panel's libraries (about 100 MB) into `plugins/modl/server/lib/`. Later boots on the same line reuse them; `--fresh` downloads them again.
- The servers run in Eclipse Temurin JRE images whose Java version follows the platform line (see below); Docker pulls them on first use.

```bash
cd testing
npm ci
cp .env.example .env    # optional, every value has a default
npm run doctor
```

The harness stops when `.env` has an unknown name or a value of the wrong kind, and names it. Command flags are `--name value` or `--name=value`, and an unknown flag is refused; a lone `--` passes everything after it on (`npm run cli -- cmd --server paper -- say --hello`, also for `npm run dev -- cmd`).

Set `MODL_TEST_ARTIFACT_SEED_DIR` to a folder that already holds the pinned jars to skip the downloads (files are copied only when their sha256 matches). `npm run cli -- deps fetch` downloads every pinned artifact and deletes the cached jars no pin names. The BungeeCord build is pinned to its GitHub release (`SpigotMC/BungeeCord`, tag `build/b<build>`); if that release is ever removed, seed the jar from that folder.

## Platform lines

The product supports Minecraft 1.8 to the latest release, Velocity 3 and 4, and Java 21 or newer for the built-in panel. `--line` picks which of those the servers run (default `latest`); `npm run cli -- lines` prints the pins, topologies, and the scenarios that apply to each line.

| Line | Paper | Velocity | BungeeCord | Bots | Java | Topologies |
|---|---|---|---|---|---|---|
| `latest` | 26.4 build 66 | 4.4.0 build 1 | build 2118 | 26.1, through ViaBackwards | 25 | all |
| `1.21` | 1.21.11 build 132 | 3.5.1 build 615 | build 2118 | 1.21.11 | 21 | all |
| `legacy` | 1.8.8 build 445 | none | build 2118 | 1.8.8 | 8 for Paper, 21 for the proxy and the modl server | `network-bungee`, `remote` |
| `folia` | Folia 26.3 build 31 instead of Paper | 4.4.0 build 1 | build 2118 | 26.1, through ViaBackwards | 25 | all |

Every line uses the PacketEvents version the build compiles against (the `packetevents` entry of `gradle/libs.versions.toml`, 2.15.1 today; its Spigot jar declares `folia-supported`, so the same jar serves Folia). The harness keeps only a checksum per version and platform in `src/lib/server/packetevents-artifacts.ts` and builds the GitHub release URL from the version, so a catalog bump fails with `add checksums for PacketEvents <version>` until that table has the new row. A container runs on the line's Java, raised to what its server needs: Java 21 for a server that hosts the built-in panel and for the modl server, Java 25 for Paper 26 and Velocity 4. `--java <version>` asks for a newer Java on every container (it cannot go below the line's Paper requirement). On `legacy`, `standalone` is not offered because Java 8 cannot host the built-in panel (the `embedded-needs-java-21` scenario checks that refusal on `remote`), and `network` is not offered because 1.8 backends have no Velocity modern forwarding; 1.8 networks run behind BungeeCord, which `network-bungee` covers. Each line keeps its own worlds and modl data in `runtime/<topology>/<line>/`, so `down --keep-data` and a later `up` on the same line pick them up again; starting another line stops the running one first. The one exception is `remote --backend compose`: the repository stack's Docker volume (modl data, database included) belongs to the topology, so every line shares it and `--fresh` on any line wipes it. A runtime folder written before the SQL storage cannot be reused: start it once with `--fresh`.

`folia` runs Folia, Paper's regionized fork, wherever the other lines run Paper: the standalone server, the servers behind both proxies, and the remote Paper. It is a line rather than a separate server switch because Folia only exists for recent Minecraft versions, so it is one more set of pins (server build, Velocity, Java, bots) and keeps its own runtime folder like any line. Folia is pinned to the newest Folia build (26.3; there is no Folia for 26.4 yet), and its bots join through ViaBackwards like those of `latest`. What differs on Folia, and how the scenarios handle it:

- Folia has no `/reload` (it disables every plugin and then throws `UnsupportedOperationException`), so `reload-twice` and `member-reload-resyncs-freeze` do not apply, and the `/reload` steps of `hosted-import`, `cloudflare-tunnel`, and `panel-port-in-use` are skipped with a note (`update-embedded` restarts the server instead).
- Folia removes the `/item` and `/data` commands, so the replay scene gives the armor to the scene player and the bot puts it on (the same on every modern line).
- `/mspt` reports no region time on Folia, so `replay-load` samples the `/tps` health report every round: the utilisation times 50 ms is the comparable tick time of the round.
- Plugins whose `plugin.yml` lacks `folia-supported` do not load on Folia: AdvancedBan, BanManager, BanSystem, and EssentialsX (vanilla mutes) imports run on Folia only where the plugin sits on the proxy; LibertyBans runs on Folia itself.

The pins live in `src/lib/artifacts.ts` and the lines in `src/lib/server/lines.ts`. `latest` and `folia` run the newest server builds even when Mineflayer cannot join them yet: every Paper or Folia server of such a line gets ViaVersion 5.13.0 and ViaBackwards 5.13.0, and the bots join as Mineflayer's newest tested version (its exported `latestSupportedVersion`, 26.1 with Mineflayer 4.39; `src/lib/server/bot-versions.ts`). The other lines' bots use their server's Minecraft version. Building the lines fails when a line's bot version is not in Mineflayer's `testedVersions`; `MODL_TEST_BOT_VERSION` overrides it on every line without that check.

The Fabric lines (`fabric-<minecraft>`, one per target in `minecraft/mods/fabric/targets.json`, which the harness and the build both validate against `minecraft/mods/targets.schema.json`, the schema every loader's targets file shares; `src/lib/server/mod-targets.test.ts` checks that the harness's schema is exactly that file) run a Fabric dedicated server with Fabric API, the modl mod, and, where PacketEvents works on that version, PacketEvents for Fabric; the 26.x lines add ViaFabric and ViaBackwards so the bots join like those of `latest`. Their versions come from the build: Fabric Loader from the catalog's `fabric-loader`, Fabric API from `fabric-api-<minecraft>` (downloaded from maven.fabricmc.net, checksums per version in `src/lib/server/fabric-artifacts.ts`, a missing one fails with `add the checksum for Fabric API <version>`). A target whose PacketEvents support is `broken` gets no PacketEvents only while the catalog's PacketEvents version is inside its `breaks` range (space-separated `>=`, `<=`, `>`, `<`, or `=` comparators). FabricProxy-Lite has one explicit build per target in `src/lib/server/fabric-artifacts.ts` (its `fabric.mod.json` ranges are open-ended, so they cannot tell whether a newer Minecraft works); the harness refuses to load when that map does not name exactly the targets. `up` (and `scenario --up`) takes `--fabric-loader newest|<version>` on a Fabric line to install another Fabric Loader: `newest` is the newest stable release listed by `https://meta.fabricmc.net/v2/versions/loader`, resolved once at `up` and kept in the environment state. That loader has no checksum pin (no version is known before the run); the Fabric installer downloads it from maven.fabricmc.net, as it does the catalog's loader. CI runs the `smoke` scenario on the newest Fabric target with `--fabric-loader newest` (the `fabric-loader` job in `.github/workflows/build.yml`; it only warns and never blocks a release), because the mod uses a Fabric Loader internal to add its libraries to the class path.

The NeoForge and Forge lines (`neoforge-<minecraft>` and `forge-<minecraft>`, one per target in `minecraft/mods/neoforge/targets.json` and `minecraft/mods/forge/targets.json`) run the loader build the catalog pins for that target: its installer is downloaded from maven.neoforged.net or maven.minecraftforge.net (checksums per build in `src/lib/server/forge-artifacts.ts`, a missing one fails with the build named), runs once in a throwaway container (`src/lib/server/forge-servers.ts`), and the server then starts from the installer's `unix_args.txt` with its library paths made absolute (`SERVER_ARGUMENT_FILE` in `docker/run.sh`). Behind Velocity they get Proxy-Compatible-Forge with modern forwarding; NeoForge 26.3 and 26.4 have no forwarding mod, so they offer only `standalone` and `remote`. On lines whose Minecraft is not one of Mineflayer's tested versions (`botsNeedVia` in `src/lib/server/bot-versions.ts`), the bots join through a ViaProxy sidecar (`bot-gateway`, `src/lib/topology/bot-gateway.ts`, pinned by sha256) that publishes the entry server's game port and translates to the server's version, since these loaders have no ViaVersion; the entry server then publishes no game port itself. NeoForge 26.4.0.34-beta refuses about a third of quick vanilla joins whether or not modl is installed; that line runs with a `join-race` entry in `known-breakages.json` (see Known breakages).

## Topologies

| Topology | Servers | Minecraft | Panel | Console |
|---|---|---|---|---|
| `standalone` | the line's game server + PacketEvents (where the line has it) + modl `mode: embedded` | `127.0.0.1:25700` | `http://127.0.0.1:18123` | `paper` (RCON 25750) |
| `network` | Velocity + modl embedded (+ PacketEvents), the line's game server as `lobby` and `survival` with `mode: behind-proxy` (one server key each, `remote.url: http://proxy:8080`), modern forwarding with a generated secret | `127.0.0.1:25701` (proxy) | `http://127.0.0.1:18124` | `proxy`, `lobby` (RCON 25751), `survival` (RCON 25752) |
| `network-bungee` | the same network on BungeeCord (build 2118) + PacketEvents for BungeeCord, BungeeCord IP forwarding (`settings.bungeecord: true` on the servers behind it) | `127.0.0.1:25701` (proxy) | `http://127.0.0.1:18124` | `proxy`, `lobby` (RCON 25751), `survival` (RCON 25752) |
| `remote` | modl server from `dist/modl-server-<v>.jar` (or `--backend compose`: the repository Dockerfile and compose stack), the line's game server with `mode: remote` | `127.0.0.1:25702` | `http://127.0.0.1:18125` | `paper` (RCON 25753), `backend` |

```bash
npm run up -- standalone
npm run up -- network
npm run up -- network-bungee
npm run up -- remote
npm run up -- remote --backend compose                     # builds the repository image first (several minutes)
npm run up -- network --without-proxy-packetevents
npm run up -- standalone --admin-email owner@example.com   # preset the owner instead of claiming with the setup code
npm run up -- network --fresh --defer-setup                # leave the claim to a scenario or the panel (see below)
npm run up -- standalone --line 1.21                       # Paper 1.21.11 on Java 21
npm run up -- remote --line legacy                         # Paper 1.8.8 on Java 8 against the modl server on Java 21
npm run up -- standalone --java 27                         # every container on eclipse-temurin:27-jre
npm run up -- standalone --fresh                           # wipe this topology's data on this line first
npm run up -- standalone --real-client                     # add ViaVersion and ViaBackwards so a newer real client can join
npm run up -- network --voice svc                          # Simple Voice Chat on the members and its relay on the proxy (UDP 25761)
npm run up -- standalone --voice plasmo                    # Plasmo Voice on the standalone Paper (UDP 25760)
npm run status
npm run down                                               # add --keep-data to keep worlds, modl data, and Docker volumes
```

One topology runs at a time. `up` refuses to start when something else holds one of its host ports; ports held by containers of its own Docker project do not count. It writes `connection.yml`, `config.yml` (`panel_login.allow_offline_mode: true`, realtime on) and `server-features.yml` for every server, seeded from the files packaged in the plugin jar, starts the containers in order and waits for the ready line, the modl boot line, and a healthy panel (the wait for the boot line has no fixed deadline while the first boot downloads the panel's libraries; it fails after 240 seconds without a download or panel line). By default the instance stays unclaimed on `standalone`, so the setup code printed to the console and saved in the setup code file is exercised; `network`, `network-bungee`, and `remote` claim it during `up` (with the printed code, then they complete the setup wizard so the panel opens normally; when the printed code is invalid, expired, or locked, the harness restarts the server that hosts the panel, which prints a new one, and retries once) because the servers behind the proxy need a server key and the remote Paper needs the API key from the panel. Completing the wizard chooses replays off and the anticheat integration off; the scenarios that need replays (`replay`, `replay-load`, `network-members`) turn them on through the panel and off again. `--defer-setup` leaves the claim, or the preset owner's first sign-in, to a scenario or to you in the panel: the servers behind the proxy then stay idle (players can join, staff tools are off) and the remote Paper is not started until `npm run cli -- connect` (or the first scenario that needs them) gets an owner session and connects them. On a fresh network, the servers behind the proxy start without a `connection.yml` so the plugin detects proxy forwarding and writes `mode: behind-proxy` itself; the harness then creates a server key named after each server (`POST /v1/panel/settings/server-keys`, scope behind proxy), fills in `remote.url` and `remote.api-key`, runs `/modlserver reload` on each, like an owner would (with `--voice` it restarts them instead, so a second start with the voice chat plugin is covered too), and waits for `[network] Connected to the modl network at`.

`down` stops every server through its console (`stop` / `end`), archives the console logs and those of the helper containers (bot gateway, release mirror, voice relay) to `reports/logs/` (kept for 14 days), removes containers and networks (and volumes, unless `--keep-data`), stops the bot daemon, and reports leftovers (`clean: true` means nothing is left and no harness port is bound). With `--keep-data` it also keeps the owner session and the API key in `runtime/<topology>/<line>/kept-credentials.json`, so the next `up` of that line (without `--fresh`) reuses them.

`--voice svc` or `--voice plasmo` adds a voice chat plugin (pins and checksums in `src/lib/voice/artifacts.ts`, the builds per platform in `src/lib/voice/hosts.ts`): Simple Voice Chat on every Paper line and the 26.4 Fabric and NeoForge and 1.20.1 Forge lines, with its proxy relay on Velocity and BungeeCord; Plasmo Voice on Paper 1.21 or newer and the same mod lines, with its Velocity and BungeeCord proxy addons and a forwarding secret passed to every server as `PLASMO_VOICE_FORWARDING_SECRET`. The voice port is published as UDP on the entry server: 25760 (standalone), 25761 (network, on the proxy), and 25762 (remote), each up by 1000 per lane slot; servers behind the proxy keep their default port inside the network. The fake voice clients do not send UDP from the host: they reach that port through the `voice-relay` sidecar (`docker/voice-relay.mjs`, one UDP socket per client), published as TCP on the same port number, because some Docker hosts (Colima with its default `ssh` port forwarder) do not forward UDP. A combination without a pin is refused at `up` with the reason. The scenario bots speak through fake voice clients (`src/lib/voice/svc-client.ts`, `plasmo-client.ts`) that play the committed opus samples of `fixtures/voice/` over the plugin channels and UDP and record which speaker each listener hears. `npm run fixture:voice` renders the samples in a pinned container; with `-- --calibration` it renders the client encoder samples of `fixtures/voice-calibration/` instead.

Minecraft containers follow a Pterodactyl egg: non-root (your uid, with a `container` entry in a mounted `/etc/passwd` and `/etc/group`, as Pterodactyl images have; Java 27's `UnixSystem` refuses a uid without one), read-only root filesystem with writable `/data` (the server directory) and a 100 MB executable tmpfs `/tmp` (as Wings mounts it), `--memory` limit (3g for servers hosting the panel, 2g otherwise) without swap (the modl server of `remote`, compose backend included, has a heap of `MODL_TEST_BACKEND_HEAP_MB` and a limit 512 MB above it), PID limit 512, all capabilities dropped, and the `SERVER_IP`, `SERVER_PORT`, and `SERVER_MEMORY` variables Pterodactyl exports (the embedded panel must ignore them). Bots are offline-mode players; a player's identity is its offline UUID (`npm run cli -- uuid <name>`).

## Scenarios

The replay scenarios import the generated protobuf code from `../proto/gen/ts` and `@bufbuild/protobuf` from `../node_modules` (paths in `tsconfig.json`), so run `npm ci` at the repository root first.

```bash
npm run cli -- list
npm run scenario -- smoke ban-kick
npm run scenario -- all                              # every scenario for the running topology
npm run scenario -- all --up standalone --down       # boot, run, tear down (also on failure or Ctrl+C)
npm run scenario -- smoke --up standalone --java 27 --down
npm run scenario -- all --up remote --line legacy --down
```

Scenarios run on every line that offers their topology unless the table names lines. `all` runs the scenarios that apply to the running topology, line, and Java; a named scenario that does not apply is reported as skipped with the reason (`embedded-needs-java-21` also needs a server below Java 21, so it skips under `--java 21`).

The `setup-*` scenarios need a fresh instance in a given setup phase (`setup-wizard` and `setup-no-console`: unclaimed without `--admin-email`; `setup-config-claim`: the preset owner has not signed in yet) and are skipped with the reason otherwise. They run first in `all`, so one fresh `--defer-setup` boot covers `setup-wizard` (or `setup-config-claim` with `--admin-email`); `setup-no-console` needs a boot of its own because the wizard claims the instance. Any other scenario first connects the servers that a deferred setup left waiting.

| Scenario | Topologies | Checks |
|---|---|---|
| `setup-wizard` | standalone, network, remote | fresh unclaimed instance: the console and the code file show the same code, 5 wrong codes lock the address out (the right code then gets `SETUP_CODE_LOCKED`), a restart of the server that hosts the panel prints a new code that claims the instance with the owner email, the wizard refuses a later step before the sign-in step is confirmed (`SETUP_STEP_OUT_OF_ORDER`) and refuses to skip that step (`SETUP_STEP_NOT_SKIPPABLE`), then every wizard step through the API: server name, panel URL check, test mail to a closed port, connected servers list, `/modl link`, staff invitation, the replays step refused (`SETUP_REPLAYS_NOT_CHOSEN`) until the replay settings are saved, step states, completion; a second claim is `SETUP_ALREADY_CLAIMED` and the code file is gone |
| `setup-no-console` | standalone, network, remote | fresh unclaimed instance claimed with only the code from the setup code file at its documented location (`plugins/modl/setup-code.txt`, or `setup-code.txt` in the data directory); the file is deleted afterwards |
| `setup-config-claim` | standalone, network, remote | preset owner (`--admin-email`): the phase is owner sign-in, nobody can claim, the owner signs in with the owner sign-in code from the file, the code is used up |
| `smoke` | all | join, tab list, chat; panel HTML, health, and setup status |
| `panel-link-login` | standalone, network, remote | owner session from the console setup code (or the owner sign-in code, or a console login code), link code from the panel, `/modl link <code>`, single-use code, `/modl panel` link logs in through `/v1/panel/auth/link`, single-use link |
| `ban-kick` | all | console ban kicks the online player over realtime, rejoin denied, and the player appeals with the code from the kick message; with punishments silent by default, an ordinary `/ban` and one with `-s -public` are not announced, one with `-public` is |
| `mute-chat` | all | console mute blocks chat for other players, also with spaces around a line, and two `/me` sent at the same moment (on `network` Velocity hands the second one straight to the server, which has to block it), unmute restores it; a voice-only mute leaves chat open and starts beside a running chat-only mute |
| `voice-mute-rule-change` | all (reference line) | a mute type switched between chat and voice and voice only applies to a muted player who stays online |
| `voice-mute` | all, with `--voice svc` or `--voice plasmo` | two voice clients hear each other, a chat and voice mute silences the speaker and shows `You are muted in voice chat` on the action bar (the `legacy` and `folia` lines included), unmute restores voice, voice-only and chat-only types close only their channel, a chat-only type switched to voice only silences a muted player and reopens their chat at once, and on networks the mute follows the player to `survival` |
| `voice-mute-expiry` | all, with `--voice` | a 12 second mute silences the speaker and voice returns on its own after it runs out |
| `voice-mute-native` | all, with `--voice svc` on Simple Voice Chat 2.7 or newer | the native forced mute silences the speaker and unmute lifts it; skipped while the pin is older |
| `voice-mute-reload` | standalone, with `--voice` (not on Folia) | a voice mute in force before `/reload confirm` with a replaced modl jar still silences the speaker afterwards, and a second `/reload` leaves one integration that enforces new mutes |
| `voice-notice` | standalone, network, remote, with `--voice` | a player is told that voice chat can be recorded once they join voice, a player already in voice is told when evidence turns on, nobody is buffered before the notice, and a player exempt in the panel is never buffered or captured |
| `voice-evidence` | standalone, network, remote, with `--voice` | a report attaches a clip of what the reporter heard, a reporter who heard nothing gets no Attach Voice, a second report of the same speech reuses the clip, and a target who quit is still captured |
| `voice-evidence-network` | network, with `--voice` | a report filed after the reported player switched servers still attaches the clip from the server where they talked |
| `voice-evidence-budget` | standalone, with `--voice` | with more speakers than the smallest voice share holds, the buffer sheds and a report still attaches a clip, and replays and voice together stay within a quarter of the heap |
| `voice-staff-capture` | standalone, network, remote, with `--voice` | staff save a player's recent voice to a new ticket with a reason, the console attaches it to that ticket, and both captures are in the audit log |
| `gui` | all (lines with PacketEvents) | `/standing`, `/report`, and `/punish` menus open, render items, and react to clicks; on networks a menu click leaves the player's own inventory as the server has it; the online players menu counts the live session in the total playtime; the staff hotbar freezes a target; the Modify button under a punishment issued in game opens the modify menu |
| `report` | all | report through the menus, ticket id in chat, the linked owner online in game gets the report alert, ticket visible through the panel API |
| `command-errors` | all | the console's `ban` without a player and a player's `/report` without one get modl's missing argument error with the usage, `modl hlep` gets modl's unknown subcommand error (`No command matches /modl hlep. Did you mean:`) instead of the `/modl` version lines, `modl help 1 extra` gets `Too many arguments. Unexpected input: extra`, and `inspect #<id>` reaches modl (`Punishment #<id> not found.`); never the server's command parser text (`Unknown or incomplete command`, `Incorrect argument for command`, `<--[HERE]`); a player's tab completion of `/report` lists the online players |
| `command-sources` | standalone; `latest`, `1.21`, and the mod lines | command blocks and `/execute as` are refused with a message that names their `config.yml` switch, sign click commands are always refused on Paper, and once a switch is on, the command block runs as the console and `/execute as` runs with the target player's role; a non-staff player gains no staff power through either |
| `target-selector` | standalone, remote | one right click with the target selector of staff mode targets the player once |
| `whitelist` | standalone, remote | the server whitelist refuses an unlisted player before modl stores anything; listed players and operators join |
| `alts` | all | two accounts from one public address listed by `/alts -p`, two from one private address not listed |
| `replay` | all (not on mod lines) | builds the replay reference scene (`fixtures/replay-scene/`, legacy 64 blocks higher), records a player who watches a second player, a summoned zombie, a dropped item, a placed and broken block, an item moved in the inventory, and chat, captures it from the console, reads the metadata and the file through `GET /v1/panel/replays/<id>` and `/file` (both 401 without a session, the file `no-store`), parses the v5 file with the generated TS proto (`src/scenarios/replay/replay-file.ts`) and asserts every scene block's name and properties, the scene's plains, jungle, and swamp biomes (modern lines), entities, equipment, player names, event order, and the overworld height; on 1.18+ also a nether run (min y 0, height 256). A share link created through the API opens logged out: its file names the player, holds the whole world and every other event at its time, and has no chat event or chat text, while staff still get the captured file with its chat; one view is counted per visitor and none for a download, and a revoked link answers 404 `REPLAY_SHARE_NOT_FOUND`. No storage URL serves the stored replay file (404). On standalone, remote, and network (where the scene is on survival and the commands run on the proxy console) the panel settings switch replays off (`/replay record` refused, the connected servers list reports replays inactive) and back on for on-demand recording only (record every player and record at flags off, restored afterwards) without a restart, `/replay status` shows nothing recorded, `/replay record` starts the recording and the status names `/replay record` and the memory, and `/replay stop` ends it at the end; two players recorded shortly after one another both have the world around them, and so do two players already online when the panel turns on Record every player, also where one of them goes past the radius. Files land in `reports/replays/` |
| `replay-load` | standalone, remote (servers that report a tick time) | 30 players first travel once to generate the terrain, then spread and gather over it with replays off and again with every player auto-recorded (server restarted before each pass); the median of the 14 per-round 5-second tick times grows by at most 5 percent of a 50 ms tick (2.5 ms) and stays under 50 ms, the live heap after a full GC (`jcmd` from a JDK container in the server's process namespace) grows by at most the replay budget plus 48 MB, and a replay is captured under load; every round also records the host's busy cores, the cores of this scenario's own processes (every running container of the topology through its `cpu.stat`, plus the harness and the bot daemon when they share the host's kernel, as on Linux CI), the rest as outside load, and the core container's throttled share; when Docker runs in a virtual machine (macOS), the same is measured on the machine the harness runs on (`machine`), so a build beside the VM counts as outside load too; the MSPT result is `inconclusive`, within the budget or over it, when at least a quarter of the rounds of either pass had outside load on half the host CPUs or more, while a heap failure always fails and names the contended budget beside it; runs in the `load` tier with nothing beside it |
| `mod-replays-unavailable` | standalone, network, remote; mod lines | with replays on for every player in the panel, a Fabric, NeoForge, or Forge server reports replays as unsupported and inactive with no memory reserved, `/replay` answers that recording is not available, and no capture folder appears |
| `voice-load` | standalone, remote, with `--voice` (servers that report a tick time) | 20 players talk in voice chat while they travel, once with voice evidence off and once with every player buffered; judged on the MSPT budget and the outside load of `replay-load`; runs in the `load` tier with nothing beside it |
| `live-load` | standalone | 38 of 40 players chat 20 lines a second together for ten minutes with the live chat rules and escalation on; at least 19 lines a second are sent, every line is logged, nothing is dropped, the ladder stays normal, a chat report filed after five minutes, while the chat goes on, is analyzed within 30 seconds, and a player who first chats after the load gets an automod episode within 60 seconds; a lost bot or a missed rate, analysis, or episode is `inconclusive` instead of failed when at least a quarter of the last minute's samples had outside load on half the CPUs or more (measured as in `replay-load`), because a vanilla, Fabric, or NeoForge server drops a player whose keep-alive answer takes 15 seconds; runs in the `load` tier beside other `live-load` jobs only, and no other work (a Gradle build included) should run beside them |
| `live-chat-rules` | all | the panel's chat rules reach the core: blocked and warned chat, a blocked private message, a pattern rule, and the blocked lines in the chat log |
| `live-chat-escalation` | standalone | a flagged line goes to the live model of a stub AI provider and becomes an episode on an automod ticket; applying it punishes and counts toward readiness, Act is refused below the bar, and the owner and two invited moderators, removed afterwards, judge enough episodes to allow it |
| `live-raid` | standalone | five players repeating one flagged line raise one raid alert and one escalation, and Measure raises none |
| `network-members` | network, network-bungee | `mode: behind-proxy` auto-detection, both servers listed as members linked to the hub (`GET /v1/panel/servers/connected`), `/proxycmd modl import litebans` refused, `/target` across servers in staff mode, hotbar vanish as a staff action, freeze within 5 seconds (latency recorded), a replay captured on survival through the hub and uploaded by survival, a stat wipe (5 second `-stat-wipe` ban, rejoin, `Executed 1 stat-wipe command(s)` on a member, `statWipeCompleted` on the punishment) |
| `member-key-scope` | network, network-bungee | a behind-proxy key gets 403 `SERVER_KEY_SCOPE` on `/v3/minecraft/players/sync` and when it starts as a core, `/proxycmd modl` refused until the key allows it and then run on the proxy (`[network] Running /modl for survival console`), revoking the key disconnects survival at once with the rejected-key warnings, a new key brings it back |
| `member-reload-resyncs-freeze` | network, network-bungee (not folia) | a player frozen on survival stays frozen after `reload confirm` on survival, once it rejoins the network hub; unfreezing releases it |
| `freeze-survives-rejoin` | standalone, network, network-bungee | a console `tp` 1,500 blocks away and walking leave a frozen player within 0.2 blocks of where they were frozen (Folia included); a player frozen by the console disconnects and joins again: `You have been frozen` is shown again and movement stays held within 0.2 blocks; the next `freeze` toggle releases it |
| `freeze-survives-death` | standalone, network, network-bungee | a frozen player who dies is held where they respawn, not pulled back to the place of death; the next `freeze` toggle releases them |
| `proxy-restart-releases-freeze` | network, network-bungee | a player frozen by the console can move again within 200 seconds of joining after a restart of the proxy alone, while the servers behind it keep running; the next freeze holds the player and the toggle after it releases them |
| `vanish-quit` | standalone | staff mode takes the linked owner's items, armor, experience, and game mode and gives every one back; vanished, the owner is missing from the `/list` of an observer (an operator without a modl role, because Paper and Folia give `/list` only to operators), dies without a death message while the observer's later death is announced, and leaves without a `left the game` line; the owner joins again visible, is listed, and leaves again: the observer sees `<owner> left the game` |
| `offline-warning` | standalone, network, network-bungee | a console `warn` while the player is away is shown (`You have received a warning from`) exactly once when they join and not on the next join; a `warn` while they play is shown exactly once |
| `offline-punishment` | all | a 1 hour mute given while the player is away does not start until they join, then runs for the full hour |
| `no-bridge-port` | network, network-bungee | a member reaches `proxy:8080` but a TCP connect to `proxy:25590` is refused, and no server prints a `[bridge]` line |
| `remote-late-backend` | remote | Paper starts before the modl server, refuses logins, then completes its late bootstrap |
| `remote-backend-outage` | remote | the modl server stops under a running Paper: `Lost the connection to the modl server at <url>; reconnecting.` once, logins refused, `Connected to the modl server at <url>.` after the start, only allowlisted modl lines, and players join again |
| `litebans-import` | standalone, remote; `latest` line | console-only LiteBans import against the test fixture: refusals (no LiteBans, player, RCON), preview, required choices, more than 100 MB uploaded, restart while processing, one file per job, kept IP history, second run without duplicates, cancel; build the fixture first with `npm run fixture:litebans` (its tables come from `minecraft/core/src/test/resources/gg/modl/minecraft/core/imports/litebans/schema.sql`, the schema the core LiteBans reader is tested against, and the harness refuses a fixture jar older than its sources) |
| `console-allowlist` | all | consoles during `up` and during play (chat, `/standing` and `/report` menus) show only allowlisted modl lines, no server warning names modl (such as Paper's PlayerLoginEvent listener warning), no console line shows raw formatting codes (`§` codes apart from the servers' own kick logs, and untranslated `&` codes in modl lines), and no console line anywhere references a package that only the bundled modl server ships |
| `reload-twice` | standalone (not on Folia or the mod lines) | `/reload confirm` twice restarts the embedded panel in the same JVM and keeps sessions working; a muted player who stays online is never heard and is not told about the mute again (`inconclusive` only when ViaVersion dropped the player in both reloads) |
| `restart-persistence` | all | graceful restart of the server holding the data keeps the claim, session, link, and bans |
| `crash-recovery` | all | `docker kill` of that server (Paper, the Velocity or BungeeCord proxy, or the remote modl server), start again, data intact |
| `panel-self-restart` | standalone, network | the loopback device of the server that runs the built-in panel goes down (`ip link set lo down` from a one-shot container in its network namespace, needs the `node:24-alpine` image), so the server cannot reach its own panel: within 150 seconds the console says `The built-in panel stopped answering. Restarting it...`, the panel comes back alone with `The built-in panel restarted. Players can join again.`, a player who was online the whole time is kicked within 5 seconds of a ban right after the restart, the Minecraft server never starts again, a banned player is refused, and a clean player joins |
| `panel-stuck-restart` | standalone | moves the panel to a `postgres:17-alpine` sidecar, pauses that container, and takes the loopback device down as in `panel-self-restart`: modl replaces the panel although the database stays frozen for 50 more seconds, the new panel starts by itself once the database answers, a banned player is refused, and a clean player joins; returns to SQLite at the end |
| `overload` | standalone, network | attacks the panel with the harness's ordinary heap in waves of 40 seconds, or 90 seconds (longer than the panel may stay silent) for unfinished bodies, the database health check, and everything at once, every wave with new connections as old ones are refused, and with `embedded.trust-proxy-headers` on, so requests come from 307 public networks, others in every wave so the rate limits of one wave do not hold back the next: unfinished JSON just under each limit and 3.9 MB of a declared 16 MB (also from one network, and chunked), number arrays, empty objects, nested arrays, and protobuf values and groups on every public body route, 200 paused readers of the largest quick responses the panel stores, unread bodies, websocket ping floods and aborted upgrades, 1,500 clients that ask for 100 health answers or pages and read none, 1,000 clients that keep asking for the database health check, and 10,000 connections, more than any panel takes; the attack runs in a `node:24-alpine` container on the Compose network, because that many connections through the port forwarding of Docker on a Mac can take the forwarding down; a wave fails when it did not land: too few bodies were read (an unfinished one counts once it is answered with a 408 or for its content, never while it waits for a slot), one kind of body or one route was never read or refused for its size, fewer than 8 readers or 100 unread requests of a kind got a 200, fewer than 50 websockets got a 101, less than 100 MB of pings was taken, or fewer connections were open at once than strangers may hold; during every wave `/v1/health` answers four times a second (not while every connection is taken), a banned player is refused and a clean player joins twice (the second time halfway through, and before the attack ends), connected servers stay linked, the live heap grows by at most a quarter of the maximum, and no console or panel log names an `OutOfMemoryError`, and the console never says that the panel stopped answering; public pages answer again within 15 seconds; a wave that breaks the panel restarts its server so the next one is judged alone; afterwards the owner's session and a fresh websocket work and the live heap after a full GC is at most 64 MB above its start; runs in the `load` tier with nothing beside it |
| `health-flood` | standalone | moves the panel to a `postgres:17-alpine` sidecar, limits that container to a tenth of a CPU, and lets 1,000 clients keep asking for `/actuator/health` for 90 seconds: a banned player is still refused, a clean player joins twice, `/v1/health` keeps answering, and the console never says that the panel stopped answering; moves back to SQLite afterwards |
| `database-move` | standalone | Settings > System > Storage > Database moves SQLite to PostgreSQL (a `postgres:17-alpine` sidecar on the compose network) and back; only the built-in panel restarts; bans, session, and online players survive; then four more round trips, so ten panel restarts in all, and the server is never killed for memory |
| `embedded-drop-in` | standalone | with an unreachable `embedded.download-url`, the panel starts from the archive in `plugins/modl/server/` without any `Downloading the built-in panel` line, and a player joins |
| `embedded-tampered-archive` | standalone | a same-size corrupted archive is refused (`... does not match this modl plugin jar` inside the `modl is not running` block, modl does not boot, joins are refused); putting the right file back brings modl back |
| `embedded-download` | standalone | `--update-fixture` only: with no archive in `plugins/modl/server/`, the plugin downloads the archive and the signed `modl-release.json` from the release mirror, keeps the archive, and a player joins |
| `cloudflare-tunnel` | standalone | `embedded.tunnel` with a well-formed fake token: the pinned cloudflared is downloaded and matches its SHA-256, the panel listens on 127.0.0.1 only, the not-connected notice appears with no other unexpected modl line, and `/reload` leaves no cloudflared behind; needs outbound HTTPS to `github.com` |
| `missing-packetevents` | standalone | Paper without PacketEvents still loads modl, which fails closed: the console repeats `modl is not running: PacketEvents is not installed...` with the fix and players are refused with a message naming PacketEvents, console `ban` answers that modl is not running, and `modl status` prints the plugin-only report; reinstalling it brings modl back |
| `menus-unavailable` | standalone, remote; lines without PacketEvents | modl runs without PacketEvents (NeoForge and Forge always): players join, punishments apply, and menu commands answer that menus are not available on this server |
| `fabric-without-packetevents` | standalone; Fabric lines | the same on a Fabric server whose PacketEvents is removed |
| `fabric-unsupported-minecraft`, `fabric-without-fabric-api` | standalone | the Fabric mod on a Minecraft version without an adapter, or without Fabric API, stops the server at mod resolution with the reason, and modl never loads |
| `neoforge-unsupported-minecraft` | standalone | the NeoForge mod on a Minecraft version without an adapter stops the server at mod loading: NeoForge names the versions the mod declares, and modl never loads |
| `panel-port-in-use` | standalone | `embedded.port` set to the game port fails closed with console `ban` refused and `modl status` still working; set to a port that is already bound gives the "Port N is already in use" message; restoring it brings the panel back |
| `wrong-member-key` | network, network-bungee | a wrong `remote.api-key` on survival repeats "rejected the API key" naming the setting and Add server, players still reach survival through the proxy; survival joins the network without a restart once the key in `connection.yml` is right |
| `wrong-remote-key` | remote | a wrong `remote.api-key` gives "The modl server at <url> rejected the API key" with the setting to fix, logins are refused; the right key connects |
| `invalid-date-settings` | standalone, remote | `locale_config.date_format: not a format` and `locale_config.timezone: Mars/Base` each print one warning naming the fallback, both on the console allowlist, and modl starts; the previous values are restored |
| `embedded-needs-java-21` | remote; `legacy` and `fabric-1.20.1` lines | `mode: embedded` on a server below Java 21 (Java 8 or 17) keeps modl loaded but failed closed: the console repeats `modl is not running: The built-in panel needs Java 21 or newer. Update Java or use mode: remote.` with the remedy, players are refused, no panel starts; `mode: remote` brings modl back |
| `setup-password-claim` | standalone, network, remote | a fresh instance is claimed with the code and the email, then the sign-in step turns on password sign-in: password sign-in needs the owner's password, a bad length is refused, password login works, and no login code is sent or printed |
| `hosted-import` | standalone, remote | a fresh instance imports a synthetic modl.gg export (120,000 filler players, 40,000 on mod servers): refusals, an interrupted upload, the review, a restart while players import, exact counts, enforcement, settings, files, and cleanup |
| `password-login` | standalone, network, remote | the owner sets a password and switches to password sign-in; failures look the same, codes are refused, changing the password ends other sessions |
| `password-staff` | standalone, remote | an invited staff member joins with a password, cannot manage credentials or rename themselves, and gets a single-use reset link from the owner that ends old sessions |
| `password-restart` | standalone | the password, the sign-in method, and the authenticator survive a restart of the server that holds the data |
| `totp-login` | standalone, network, remote | the owner enrols an authenticator; a replayed code is refused, a password sign-in is challenged, codes and recovery codes complete it once |
| `second-factor-required` | standalone, remote | the owner cannot require 2FA without one; once required, the last factor cannot be removed |
| `ai-chat-report` | standalone | chat reports reach a stub AI provider through the panel's connection: verdicts, negotiation, failures, limits, SSRF rules, and configuration-managed fields (sets `embedded.ai` in `connection.yml` and restores it, restarting the server twice, which disconnects every bot) |
| `ai-voice-report-api` | standalone | a voice-only report filed with the instance key is transcribed by the AI stub, analysed only after its transcript exists, charged by submitted seconds, and applied only while automated voice actions are on |
| `ai-voice-report` | standalone, with `--voice` | one player talks in voice chat and a player who heard them reports them with the voice attached; the AI stub transcribes the clip, the ticket gets a suggestion that quotes the phrase, and the ledger is charged by submitted seconds |
| `live-voice` | standalone, network, remote, with `--voice` | live voice moderation in Observe: an unwatched player is never transcribed and their segment is refused with 403, a watched player's unflagged speech leaves no stored file, no log entry, and no ticket, a flagged phrase becomes a one-track clip on an automod episode without a punishment, an open microphone is counted without a ticket, and a segment is refused with 409 once live voice is off |
| `ai-voice-report-on-open` | standalone | with transcription on open, a voice report stays untranscribed until a staff session opens it, then is transcribed and analysed |
| `transcription-real` | standalone | a Speaches sidecar with faster-whisper tiny.en answers the transcription connection test with the probe phrase (downloads the model from Hugging Face) |
| `advancedban-import` | standalone, network, network-bungee, remote | the real AdvancedBan 2.3.0: punishments made with its commands on its HSQLDB arrive in modl after it is removed |
| `libertybans-import` | standalone, network, network-bungee, remote | the real LibertyBans 1.1.4: punishments made with its commands arrive in modl, read through its own connection while it runs |
| `banmanager-import` | standalone, network, network-bungee, remote | the real BanManager 7.11.0: punishments made with its commands on its H2 database arrive in modl, read through its own connection |
| `bansystem-import` | standalone, network, network-bungee, remote | the real BanSystem 3.1 (BanSystem mit IDs): ID punishments on its SQLite database arrive in modl, read from a copy while it runs (on a proxy with Floodgate, which BanSystem needs there) |
| `vanilla-import` | standalone, network, network-bungee, remote | `banned-players.json`, `banned-ips.json`, and EssentialsX 2.22.0 mutes made with real commands arrive in modl (on a network: made on lobby, copied to the proxy) |
| `vanilla-import-mods` | standalone, remote; mod lines | the `banned-players.json` and `banned-ips.json` of a Fabric, NeoForge, or Forge server arrive in modl (written in the server's own format, because modl replaces `/ban` there) |
| `libertybans-stopped-import` | standalone, remote; `latest`, `1.21`, and `folia` lines | the real LibertyBans 1.1.4: after the plugin is removed, modl reads a copy of its HSQLDB files |
| `banmanager-stopped-import` | standalone, remote; `latest` and `1.21` lines | the real BanManager 7.11.0: after the plugin is removed, modl reads a copy of its H2 files |
| `bansystem-stopped-import` | standalone, remote; `latest` and `1.21` lines | the real BanSystem 3.1 (BanSystem mit IDs): after the plugin is removed, modl reads a copy of its SQLite files |
| `advancedban-mariadb-import` | standalone, remote; `latest` and `1.21` lines | the real AdvancedBan 2.3.0 on a MariaDB server: punishments made with its commands arrive in modl, read over the network while it runs |
| `update-check` | remote | the release check shows the offer, notifies once across restarts, honours dismissal, and sends nothing when switched off |
| `update-jar` | remote | Update now installs a signed patch of the server jar, keeps the data, and survives a clean stop |
| `update-jar-rollback` | remote | a broken release returns the server jar to the old version and restores the database |
| `update-jar-interrupted` | remote | a SIGKILL during an update is finished or rolled back by the next start, never both |
| `update-backup-failure` | remote | an unwritable backups folder refuses Update now and aborts a manual upgrade without changing anything |
| `update-manual-guard` | remote | a manual upgrade backs up, refuses a downgrade, and the old jar undoes a failed upgrade by itself |
| `update-embedded` | standalone, network | Update now swaps a patch of the built-in panel in place; another line is offered together with the servers |
| `update-embedded-rollback` | standalone | a broken payload returns the built-in panel to the packed version with its data and without a stuck lock |
| `update-servers-patch` | standalone, network, network-bungee, remote | every server follows a patch of the panel with its next restart, also after a kill and after being offline during the update |
| `update-servers-line` | standalone, network, network-bungee, remote | one Update now moves the panel and every server to another version line, and nothing switches before every server is ready |
| `update-servers-hold` | network | a server with `update_checker.install` off holds the update until Continue, and follows once it is switched on again |
| `update-servers-cancel` | network | Cancel stops an update before the restart and returns a server that already runs the new version |
| `update-servers-rollback` | standalone, network, network-bungee | a new version whose panel does not start returns to the previous file and database with the next restart |
| `update-servers-rollback-jar` | remote | a server jar that does not start on the new version returns by itself and takes the updated server back with it |
| `update-servers-failed-start` | standalone, remote | a plugin or mod that does not start returns to the previous file, stays there, and is offered again by Try again |
| `version-mismatch` | remote | older and newer plugins are denied with the remedy, a refused running plugin stays quiet, and a backend rollback heals it without a restart |
| `member-version-mismatch` | network | a server behind the proxy with another line degrades while players still join, and recovers after the jar fix |
| `update-docker` | remote | the compose deployment reports Docker, refuses Update now, and names the image tag of the offered release |

Every other plugin import seeds the real plugin (a pinned jar) with its own console commands, runs `/modl import <source>` with its preview and confirm, checks punishments, pardons, notes, and history through the API, and then lets modl alone refuse the banned player; `npm run cli -- lines` names the reason where a line or proxy has no such import. On a proxy, the proxy version of the plugin runs on the proxy (BanManager's Velocity or BungeeCord jar; BanSystem with Floodgate, which it needs there), and modl's commands with the same names are switched off in the proxy's `config.yml` while it is seeded and restored afterwards; vanilla is seeded on `lobby` and copied to the proxy as the wiki describes.

`--update-fixture` builds and signs six test releases from the working tree into `.cache/updates/` and starts the servers on the base one (the mod lines on its mod jar):

| Release | Version | What it is |
|---|---|---|
| `base` | `<major>.<minor>.<patch>` | `modl.version` without a pre-release suffix, because a pre-release is compatible only with itself and could never take a patch |
| `patch` | `<major>.<minor>.<patch+1>` | a working patch |
| `broken` | `<major>.<minor>.<patch+1>` | the patch with a migration that fails in the server jar and the embedded archive |
| `broken-plugin` | `<major>.<minor>.<patch+1>` | the patch with a default locale file that is not a locale in the plugin and mod jars, so modl fails to start on the server |
| `minor` | `<major>.<minor+1>.0` | a working release of another line |
| `broken-minor` | `<major>.<minor+1>.0` | `minor` with the failing migration |

The `update-servers-*` scenarios check that the servers follow the panel. No tier runs them; these starts cover every way a server replaces its own file (rerun `./gradlew dist` afterwards):

```bash
update_servers() { local topology="$1" line="$2"; shift 2; npm run scenario -- "$@" --up "$topology" --line "$line" --update-fixture --down; }
update_servers standalone latest update-servers-patch update-servers-line update-servers-rollback update-servers-failed-start
update_servers standalone 1.21 update-servers-patch update-servers-line
update_servers standalone folia update-servers-patch update-servers-line
update_servers network latest update-servers-patch update-servers-line update-servers-hold update-servers-cancel update-servers-rollback
update_servers network-bungee legacy update-servers-patch update-servers-line update-servers-rollback
update_servers remote legacy update-servers-patch update-servers-line update-servers-rollback-jar update-servers-failed-start
for line in fabric-1.21.11 neoforge-1.21.11 forge-1.20.1; do
  update_servers standalone "$line" update-servers-patch update-servers-line update-servers-failed-start
done
```

Every scenario on every line and topology, one at a time (each command boots, runs, and tears down; the matrix runs the same jobs in parallel and repeats a scenario only where its coverage asks for it):

```bash
for line in latest 1.21 folia; do
  for topology in standalone network network-bungee remote; do
    npm run scenario -- all --up "$topology" --line "$line" --defer-setup --down
  done
  npm run scenario -- all --up remote --backend compose --line "$line" --defer-setup --down
  for topology in standalone network remote; do
    npm run scenario -- setup-no-console --up "$topology" --line "$line" --defer-setup --down
    npm run scenario -- setup-config-claim --up "$topology" --line "$line" --defer-setup --admin-email owner@modl.test --down
    npm run scenario -- setup-password-claim --up "$topology" --line "$line" --defer-setup --down
  done
  for topology in standalone remote; do
    npm run scenario -- hosted-import --up "$topology" --line "$line" --defer-setup --down
  done
done
npm run scenario -- all --up network-bungee --line legacy --down
npm run scenario -- all --up remote --line legacy --down
npm run scenario -- smoke --up standalone --java 27 --down
```

Every step also fails on new console problems (ERROR, FATAL, warnings with stack traces, lines with `§` codes outside the servers' own kick logs, modl lines with untranslated `&` codes) on any server, except the benign patterns in `src/lib/console/console-policy.ts` and the expected first-start notice of the servers behind the proxy during `up` (and for as long as a deferred setup leaves them waiting for a server key). The console allowlist (`EXPECTED_MODL_LINES`) lists every line modl is meant to print; the leak check derives the server-only packages from the jars under `lib/` in the embedded archive (`dist/modl-embedded-<version>.zip`, or the base test release with `--update-fixture`), minus everything the server jars, PacketEvents, the plugin itself, and the plugin's runtime libraries under `plugins/modl/lib/` provide, and caches the packages of each jar in `.cache/console-leaks/` (keyed by the jar's content, so a new modl build reads only its own jars again). Reports with all checks and evidence are written to `reports/scenarios/<topology>/<scenario>--<line>--<time>.json`. Archived logs, matrix, scenario, and flow reports, and the console leak index are deleted after 14 days by the runs that write them; `reports/review/` is kept. A failed scenario also keeps the end of the panel log beside its report (`.server.log`, at most 2,000,000 characters: the built-in panel's `server.log`, or the output of the separate server), without login codes, setup codes, invitation links, and keys.

A scenario that changes a server's settings puts them back in its own `finally`. When the server already recovered in place, `withRecovery` (`src/scenarios/server/recovery.ts`) skips the restart; when only a restart would apply the restored settings and nothing is checked after it, the scenario calls `t.oweRestart(server)` instead of restarting. The next scenario restarts the servers that are owed first, unless it declares `restartsCoreFirst` (stopping the core server is the first thing it does to it; it fails when it did not), and a run without `--down` settles what is still owed before it ends, so the environment is left clean. Owed restarts are kept in `runtime/state.json`, so an interrupted run does not lose them.

A server container that exits without the harness stopping it ends the run: the scenarios after it are listed as failed with `not run: <server> exited (code <n>)`. One that exits during the last scenario adds the failed result `servers-still-running`. After three scenarios in a row failed twice, `--retry-failed` gives no second attempts until a scenario passes. The scenario summary also lists the console problems of the first boot (`bootProblems`) and, with `--down`, the anonymous and shared memory of each server just before the teardown (`memory`) and the servers that did not stop cleanly at it (`uncleanStops`); none of these fails the run.

## Driving it by hand

```bash
npm run cli -- cmd ban Steve griefing           # console command (stdin), prints the console lines it caused
npm run cli -- cmd "alts Steve -p" --expect "Page"
npm run cli -- cmd glist all --server proxy
npm run cli -- rcon lobby list                  # Paper RCON, direct reply
npm run cli -- logs proxy --tail 100 --grep network
npm run cli -- mark                             # then: errors --since-mark, logs <server> --since-mark
npm run cli -- errors
npm run cli -- audit paper
npm run cli -- restart proxy                    # also stop, start, kill
```

Bots stay connected between calls through a background daemon on a random loopback port (stopped by `down` or `bot stop`). The daemon only answers requests that carry the random token from `runtime/botd.json` (written with mode 0600) and rejects any request with an `Origin` header, so web pages cannot drive it.

```bash
npm run cli -- bot join Alice
npm run cli -- bot run Alice /report Bob
npm run cli -- bot do Alice window
npm run cli -- bot do Alice click slot=20
npm run cli -- bot do Alice recent limit=30
npm run cli -- bot actions
```

Panel and API:

```bash
npm run cli -- instance                         # panel URL for Playwright, setup phase, setup code, and code file, session
npm run cli -- login                            # owner session: reuse, claim, owner sign-in code, or console login code
npm run cli -- setup-code                       # latest setup code printed to the console
npm run cli -- setup-code --file                # the code in the setup code file at its documented location
npm run cli -- connect                          # after up --defer-setup: owner session, then connect the waiting servers
npm run cli -- link-code
npm run cli -- api GET /v1/panel/auth/me
npm run cli -- api POST /v1/minecraft/panel/login-link '{"minecraftUuid":"..."}' --auth api-key
```

Panel sessions are the `MODL_SESSION` cookie plus the session key from the login response, sent as `X-Modl-Session-Key` on every `/v1/panel/**` request; the harness keeps both in `runtime/state.json` (across `down --keep-data` in that line's `kept-credentials.json`) and redacts the key from printed responses. Open the `panel` URL from `instance` in the Playwright MCP to test the UI against the same instance; `setupPage` is the setup wizard, which asks for the setup code (or the owner sign-in code) until the owner has signed in. The harness's own claims and owner sign-ins complete the wizard so the panel does not send the owner there; boot with `--defer-setup` to walk it in the browser.

## Dev network (permanent, for playing by hand)

`npm run dev -- <command>` runs a realistic local network that stays up until you stop or reset it: you join it with your own Minecraft account, open the real panel, and watch every log, while bots fill the servers. It is separate from the test topologies: its own Docker project and network (`modl-devnet`), its own ports, and its own data in `.dev/` (never under `runtime/`, never removed by the harness's `down`). The harness and the dev network can run at the same time.

| Server | What | Reached at |
|---|---|---|
| `proxy` | Velocity 4.4.0 in online mode, modl `embedded` (the panel), PacketEvents, ViaVersion 5.13.0 + ViaBackwards 5.13.0 + ViaRewind 4.2.1 | `localhost:25565` (your account), panel `http://localhost:18200` |
| `botgate` | a second Velocity 4.4.0 in offline mode in front of the same two servers (same plugins), modl `remote` against the panel with its own server key, like a second proxy of a real network | `localhost:25566` (bots) |
| `latest` | Paper 26.4 on Java 25, the default server (`try`), modl `behind-proxy` with its own server key, PacketEvents | `/server latest` |
| `legacy` | Paper 1.8.8 on Java 8, modl `behind-proxy` with its own server key, PacketEvents | `/server legacy` |
| `logs` | Dozzle log viewer for every dev network container, bound to 127.0.0.1 | `http://localhost:18201` |
| `panel-log` | follows the built-in panel's `plugins/modl/server/logs/server.log`, so it shows up in the log viewer | |

Each port is taken from the table when it is free, else the nearest free one (never a harness port of any slot: `harnessHostPorts()` in `src/lib/docker/host-slot.ts`, built from the topology port table `TOPOLOGY_BASE_PORTS`); `up` and `status` print the ones in use. The panel port is fixed at the first boot (`embedded.port` and `embedded.public-url` name it).

Design notes:

- ViaVersion runs on the proxies, not on the servers: current ViaVersion needs Java 17, and Paper 1.8.8 runs on Java 8. On Velocity it translates per backend, so a 26.x client reaches the 1.8.8 server (ViaVersion) and older clients reach the 26.4 server (ViaBackwards, and ViaRewind for 1.7 and 1.8 clients). Its `velocity-servers` map names each backend's protocol: `latest` is read from `version.json` in the pinned Paper jar on every `up` and `rebuild`, `legacy` is 47 (Paper 1.8.8 predates `version.json`).
- Forwarding is Velocity `legacy` (BungeeCord-style) on both proxies, because Velocity has one forwarding mode per proxy and Paper 1.8.8 cannot do modern forwarding. Legacy forwarding is safe only when nothing but the proxies can reach the servers: `latest` and `legacy` publish no port and are reachable only on the dev network's Docker network (`settings.bungeecord: true`, `online-mode=false`).
- Realistic defaults: a normal survival world on both servers (not superflat), view distance 8, normal difficulty, spawn protection 16, whitelist off, nobody is op, MOTD `modl dev network`, bStats off on every server. Memory limits: proxy 3328 MB (2 GB heap, as the built-in panel asks), bot gate 704 MB, latest 1664 MB, legacy 1024 MB, log viewer, and panel log 160 MB, about 6.7 GB in total; direct memory is capped at 192 MB per server. Every container has a read-only root filesystem and no capabilities, and every one except the log viewer is non-root: the log viewer mounts the Docker socket read-only, is bound to 127.0.0.1, and has its actions and shell off. Docker logs rotate at 3 files of 10 MB.
- Configs are written only once, at the first boot of each server; later edits (by you or on request) are kept. Plugin jars are installed at the first boot and replaced only by `rebuild`.
- The panel setup is left to you: `up` prints the setup code while the panel is unclaimed. Until then `latest` and `legacy` idle without a server key (players can join) and the bot gate is not started. After you finish the setup, `connect --email <your owner email>` signs in as the owner (the email code is read from the proxy console when no SMTP is set; with SMTP, pass `--code <emailed code>`), creates the server keys `latest` and `legacy` (behind a proxy) and `botgate` (proxy), writes them into `connection.yml`, reloads the servers, and starts the bot gate. A later `connect` replaces every key the panel no longer accepts, revoked ones included. The owner session is kept in `.dev/state.json`, so later `up` runs connect on their own; when that file is broken, every command names it and stops, and `reset --yes` still works.

```bash
npm run dev -- up                                  # boot or resume; prints join address, panel, logs, and setup code
npm run dev -- status                              # servers, modl state, panel setup, bots
npm run dev -- connect --email you@example.com     # after the panel setup
npm run dev -- logs latest --follow                # or proxy, botgate, legacy, panel (server.log); no name: all
npm run dev -- cmd legacy op YourName              # console command on proxy, botgate, latest, or legacy
npm run dev -- restart latest                      # or no name for the whole network, proxy first
npm run dev -- rebuild                             # install the current dist/ build, restart in order, keep data
npm run dev -- bots add 5 --server legacy --behavior pvp   # behaviors: idle, wander (default), chat, pvp
npm run dev -- bots list
npm run dev -- bots remove all
npm run dev -- down                                # stop everything; worlds, plugins, and the panel data stay
npm run dev -- reset --yes                         # delete .dev/ (worlds, plugin folders, panel data)
```

`MODL_DEVNET_HOME` (a folder) and `MODL_DEVNET_PROJECT` (a Docker project name) run a second, separate dev network, for example a throwaway one to try something without touching yours; stop the other one first, since both use the same ports.

Bots are offline-mode Mineflayer players of the `latest` line's bot version (Mineflayer's newest tested version, translated by ViaBackwards on the bot gate) that join through the bot gate and, with `--server legacy`, switch with `/server legacy` (ViaVersion translates for them). A background daemon (`.dev/botd.json`, token-protected like the harness's) keeps them online until `bots remove` or `down`; a bot that is disconnected rejoins after 20 seconds and gives up after 15 failed joins.

## Matrix, screenshots, flows, and verify

```bash
npm run cli -- matrix --tier quick      # standalone and network on latest, side by side (about 9 min)
npm run cli -- matrix --tier full       # every Paper line, every topology on latest, the setup variants, Java 27 (before a release)
npm run cli -- matrix --tier fabric     # every Fabric line standalone, the oldest and newest also on network and remote
npm run cli -- matrix --tier neoforge   # the same for NeoForge (network only where a forwarding mod exists)
npm run cli -- matrix --tier forge      # the same for Forge
npm run cli -- matrix --tier load       # replay-load, voice-load, and live-load at the places full, fabric, neoforge, and forge give them (before a release)
npm run cli -- matrix --tier all        # full, fabric, neoforge, and forge in one run (--tier full,fabric combines some of them)
npm run cli -- matrix --tier full --failed    # only what did not pass in the saved runs, or was planned in one but never ran
npm run cli -- matrix --tier full --continue  # leave out what already passed on exactly the same code and builds
npm run cli -- matrix --tier full --only smoke,gui --lines latest,folia  # a part of the tier
npm run cli -- matrix --tier full --plan  # the jobs, their estimates, and the planned time, without running anything
npm run cli -- matrix --tier full --plan --lanes 3 --memory 12288  # the same plan for 3 lanes and 12 GB, without asking Docker
npm run shots                           # screenshots of every screen; changed ones go to the review page
npm run review                          # http://127.0.0.1:18300: before, after, diff, Approve, comments
npm run flows                           # real UI flows against the seeded panel
npm run serve                           # keep the seeded panel up until Ctrl-C (owner@modl.test, codes in docker logs modl-shots-<checkout>-backend)
npm run shots:down                      # remove the panels that a killed run or --keep-up left
npm run verify                          # the gates for the uncommitted changes (add --e2e for the quick matrix)
npm run verify -- --quick               # only type checks, cached lint, and tests while you work; never counts as verified
```

- Docker projects and containers are named `modl-testing-<checkout>-<topology>` (`modl-testing-<checkout>-<lane>-<topology>` in a lane), where `<checkout>` is a hash of this `testing/` folder's path, so `--fresh` and `down` in one checkout or worktree never remove another's containers; when another checkout's containers hold the ports, `up` names that checkout.
- The matrix runs its jobs on parallel lanes, longest first: `--lanes` defaults to one lane per 2 Docker CPUs (at most 5), and a job starts only while the container memory limits of the running jobs fit in Docker's memory (minus 1 GB); a short job may run ahead of a waiting large one only when it ends before the large one could start (a job that has run past its estimate is expected to end within a quarter of its estimate, at least a minute), and a job runs alone (`runsAlone` in `--plan`) when it is larger than the whole budget or `"alone"`: a scenario that needs a quiet machine declares `exclusive` and gets a job of its own in the `load` tier, on a server whose setup is already finished; the other tiers leave it out and say so. `"alone"` (`replay-load`, `voice-load`) starts only on an idle pool with nothing beside it, and `"load"` (`live-load`) runs only beside other `"load"` jobs, with the normal CPU share of a lane. A `"load"` job that fails or stays inconclusive runs once more alone after all others: a pass there counts as flaky, and an inconclusive result never rescues a failure. Before the first job the matrix checks that every built file its jobs need is there (the plugin jar, the embedded archive, the server jar, the mod jars, and what a scenario `requires`, such as the LiteBans fixture) and names all missing ones at once; then it installs every server its jobs need once; when an install fails there, the jobs of that line try it again themselves. Each job counts its containers' memory limits plus 512 MB for sidecars. Each job also gets a CPU budget (`MODL_TEST_CPUS`): Docker's CPUs divided by the lanes (at least 1), or all of them for a job that runs alone (with `--lanes` and `--memory`, 2 CPUs per lane). `up` splits `MODL_TEST_CPUS` over the topology's containers by their memory limits (at least 1 each) and gives each one a `cpus` limit and `-XX:ActiveProcessorCount`, so every JVM sizes its GC and compiler threads for its share instead of the whole Docker VM; without `MODL_TEST_CPUS` (a hand-run environment) containers have no CPU limit. Paper and Fabric servers start with `-Xms` equal to `-Xmx`, and every server's heap is its container memory limit minus a non-heap reserve (`MODL_TEST_EMBEDDED_NON_HEAP_MB`, 1536 MB on the server that hosts the panel, which holds the panel's class metadata, code, and native memory through two `/reload`s; `MODL_TEST_MEMBER_NON_HEAP_MB` and `MODL_TEST_REMOTE_PAPER_NON_HEAP_MB`, 768 MB on the others), so a 3 GB panel host runs a 1536 MB heap. Lane `n` uses port slot `n` (`MODL_TEST_SLOT`, 0 to 7): every host port moves up by `1000 * n` and every Docker subnet by `n`, so two environments of one topology can run side by side (set `MODL_TEST_SLOT` yourself to run a second environment by hand). More Docker CPUs and memory (the Colima or Docker Desktop VM) mean more lanes. `--memory <MB>` stands for Docker's memory (default: what `docker info` reports); with both `--lanes` and `--memory` the matrix never asks Docker. `--plan` prints the planned time for that capacity; when Docker is not reachable and the flags do not name it, the plan lists the jobs with `capacityUnknown` set and no planned time.
- A scenario's `coverage` decides where the matrix repeats it: on every line or only the tier's reference line (`latest`, or the newest line of the tier's loader), and on every topology, one per core platform (the software and version that runs the core: Paper 26.4, Paper 1.21.11, Paper 1.8.8, Folia, Velocity 4, Velocity 3, BungeeCord), one per backend (the built-in panel or the separate server), one per voice host (each core platform of a line, for each voice plugin), or one. Every scenario declares its coverage (`COVERAGE.everywhere` for most); platform-neutral scenarios declare a narrower one: plugin imports and `offline-punishment` run once per core platform, sign-in, 2FA, the hosted and LiteBans imports, and the AdvancedBan MariaDB import on the reference line once per backend, AI, live chat, the tunnel, database move, and the refused mod starts once, `replay-load` once per line. `--plan` also lists the scenarios no tier runs, each with its reason. The setup variants (`setupPhase` other than the wizard) get a fresh job each, with `--admin-email` for the owner sign-in phase. Each line's `matrix` role in `src/lib/server/lines.ts` places it: every topology runs (with setup deferred) on the `current` lines (`latest`, `1.21`, and `folia`), the topologies of a `legacy` line (BungeeCord and remote on `legacy`) run with setup during `up`, and each `mod` line belongs to its loader's tier (`fabric`, `neoforge`, or `forge`); the compose backend runs its full suite on `latest`, and planning fails when a scenario that applies to the tier gets no place. The scenario commands themselves ignore coverage: `scenario all` still runs everything that applies.
- A run is saved in `reports/matrix/<time>/` before its first job and again after every job (`summary.json` with the whole plan and every result, `summary.md` to read), so a run that was killed keeps what it proved; runs are kept for 14 days. `--failed` runs only the scenario places whose newest saved result is not a pass: failed, inconclusive, skipped, or planned in a saved run but never run (a known breakage is not a failure). Places that no saved run planned are left out, and their number is named. It ignores which build that was, so it fits the loop of fixing and trying again. `--continue` leaves out the places whose newest result on exactly the same inputs is a pass from the last 3 days, and lists them under "Carried over"; the inputs are the built jars, every tracked and new file of the repository except Markdown, `wiki/`, `listings/`, and unit tests, and the harness settings (not lane, slot, CPU budget, or log level). For both, a job proves nothing when its claimed start failed, its teardown left something behind, it gave no summary, or an input changed before it ended, so do not edit the checkout during a run you want to continue. `--continue` never applies to the `load` tier; start the full run before a release without it, because images and services from outside may change within the 3 days. `--only` and `--lines` keep the matching places of the tier. A run with `--only`, `--lines`, or `--failed` says `partial` in its summary and result: it passes when its part passes, and does not stand for the tier. `full`, `fabric`, `neoforge`, and `forge` can share one run (`--tier full,fabric`, or `--tier all`); `quick`, `ci`, and `load` run by themselves.
- Jobs longer than 20 minutes are split into parts that each boot fresh; the setup wizard runs once per kind of server (topology, line, and variant), first in the first part, and the other parts start with `--claim`, which boots with the setup deferred, connects the servers, finishes the setup before the first scenario, and fails, without a retry, when a console prints a problem meanwhile. Each scenario goes to the lightest part, longest first, so the parts end at about the same time. Estimates come from `.cache/scenario-timings.json`, which every matrix job updates with the measured seconds of each passed scenario and, when every scenario passed at once, of the boot (claimed servers apart from servers that wait for the wizard), kept apart per topology, line (the lines of one mod loader share one), and backend or Java variant; the estimate is the lowest of the last 5 measurements, so planned times are those of a quiet machine; a place without its own measurement borrows the average of the same topology, then of every place, and a scenario or boot measured nowhere counts 45 or 90 seconds.
- Matrix jobs run with `--fresh --down --retry-failed`; each lane (`MODL_TEST_LANE`) keeps its state in `runtime-lanes/<lane>/`. A scenario that only passes on its second attempt is listed as flaky; a known-broken first attempt is not retried, and a retry rescues a failure only by passing (see Known breakages). An `inconclusive` scenario (a measurement taken on a host busy with work from outside the scenario) is retried too; one still inconclusive after its retry is counted and listed as inconclusive and does not fail the job, while a failed attempt stays failed when its retry is inconclusive; in the `load` tier such a result is not proven, and the tier fails. The scenario summary reports `down` as `teardown`, apart from the scenarios; leftovers make it fail. A planned scenario that is skipped fails its job and is listed with its reason. A job that is interrupted, runs past 60 minutes (or 4 times its estimate, when that is longer), or exits non-zero counts as failed. Ctrl-C, SIGTERM, or SIGHUP stops the running jobs and starts no further job; the jobs not started are listed as such and fail the matrix. The summary is `reports/matrix/<time>/summary.md`; it also shows, for information only, console problems of the first boot, servers that did not stop cleanly at the teardown, and the highest memory each server used.
- The matrix code lives in `src/matrix/`: `plan.ts` (tier to jobs, coverage, parts; pure), `selection.ts` (tiers, `--only`, `--lines`, `--failed`, and `--continue`; pure), `saved-runs.ts` (the saved runs and the one rule for what counts as passed), `run-inputs.ts` (the fingerprint of what a run tests), `built-files.ts` (the check for missing files), `schedule.ts` (memory admission, backfill, and the simulated time; pure), `capacity.ts` (lanes and memory from the flags or Docker), `installs.ts` (one install per server before the first job), `run.ts` (job processes, lanes, and signals), `rerun.ts` (the rerun alone), and `report.ts` (job summaries and `summary.md`); `plan.test.ts` and `schedule.test.ts` pin the placement, the parts, and the scheduler.
- Screenshots run beside any topology (compose project `modl-shots-<checkout>`, where `<checkout>` is the checkout id of the topologies' names, with the harness labels; `down` removes only its topology's compose project and the containers the harness started with `docker run` (one-shots and sidecars, label `gg.modl.testing.run`), so it never touches it; port 18130 or the next free one that is not a harness port of any slot). The panel's clock is faked with libfaketime, so every run starts at the same virtual time, and the data is a snapshot of `src/seed/dataset.ts` played through the real API over 30 virtual days, followed by two automod tickets that live moderation opens against the AI stub (`src/shots/automod.ts`; chat moderation stays on Observe) (cached in `.shots/datasets/`, rebuilt when the seed or a harness file it builds on, the provisioning defaults, the starter articles, the SQLite migrations, or the version change; after any other backend change that affects the data, use `--rebuild-dataset`). A picture counts as changed when one pixel differs clearly or more than 0.05 percent of its pixels differ faintly. Baselines live in `.shots/baseline/` and change only through Approve or `--baseline`: Approve takes exactly the pictures on the page, and when a newer run replaced them the page reloads and asks you to look again; `--baseline` takes the pictures of its own run only, and with `--only` it leaves every other screen and its comments alone. Comments from the review page are collected in `reports/review/feedback.md`. `--only <id>` captures matching screens, `--check` only reports render problems. Ctrl-C, SIGTERM, and SIGHUP remove the panels of a run.
- Setup and panel screens are captured side by side on two panels, several pages at once. A picture is taken only when the page is ready; a page that is not ready after one retake is reported without a picture, and `--baseline` refuses while any screen has a problem.
- Flows cover sign-in, the player window (a failed request with Retry and a punishment form during an upload included), tickets, reports, voice clips, replay labels and share links, automod, public appeals, staff and roles, the audit log, the default language, and a save and reload of every settings page. `src/shots/flows/flows.ts` lists and runs them; they live in one `src/shots/flows/flows-<area>.ts` per area over `flow-context.ts`, `flow-api.ts`, and `flow-ai.ts`. They run on up to 4 panels, which all start before the first flow and stop after the last, each with its own AI stub, because Chrome on Linux can drop page loads when a container or its network appears or disappears (the GitHub job also turns off IPv6 for new interfaces). They write `reports/flows/<time>/flows.md` with a screenshot of every failure. A failed flow runs again on a fresh panel when at most 5 failed, and still fails the run.
- Verify maps every changed path to its gates: `lombok.config` and the Gradle wrapper run the full Java build, the Docker files (`Dockerfile`, `.dockerignore`, both compose files, and `.github/scripts/image-smoke.sh`) run the image build and smoke, and a path no gate covers (workflows, `dev/`, and other repository files) is reported and leaves the diff unverified. `Dockerfile` and `docker-compose.yml` also run the backend build, because backend tests read them, a wiki change runs the panel and harness checks, and every other change except `README.md`, `listings/`, and `releases/README.md` runs the harness check. Independent gates run side by side and write their output to `.verify/logs/`. `--quick` names the full gates it leaves out and never records the diff as verified.

## Known breakages

`known-breakages.json` records third-party failures the harness cannot fix (checked by zod when a suite starts and by `npm run test`). Each entry names its `id`, the `scenarios` (or `"all"`), `topologies`, and `lines` it covers, the `pins` it is bound to (artifact ids of `src/lib/artifacts.ts`, or `server:<line>` for the server build of a line, whose version is that build's pinned loader build or Paper build, for example `26.4.0.34-beta`; each with its exact version), a `symptom` regular expression, an `upstream` note, `since` (a date), and its `effect`: `failure` (the default) or `join-race` with `retries` and a `console` regular expression, for a server that refuses some joins at random.

- A failure there whose reason, failing step error, or failing step console problems (message or trace) match the symptom gets the status `known-broken`: it is counted apart (`knownBroken`), keeps `ok` true, is listed under `knownBreakages` in the scenario summary and under "Known breakages" in the matrix summary, and is not retried by `--retry-failed`.
- A failure that does not match stays a failure (and is retried).
- A pass there fails with `known breakage <id> no longer happens; remove it from known-breakages.json` (`failure` entries only).
- A `join-race` entry hands its symptom to the scenario's bots. A bot refused with a reason that matches is paired with the first console problem that matches `console` and appeared since that join started, and joins again, up to `retries` times; a refusal without such a problem stays a failure. A console problem that matches `console` and appears during a successful join is paired with that join. Only paired problems do not fail their step; they stay on the step as `knownProblems`, and any other matching problem is a console problem like the rest. Each pairing (a refused join with its console problem, or a join with the problem it logged) is recorded once in the scenario report (`knownOccurrences`). A pass with recorded occurrences counts as flaky (with the entry id in the scenario summary and under "Flaky" in the matrix summary), never as a clean pass; a run whose retries ran out is `known-broken` only when its last refused join was itself paired (`pairedRefusal` on the failing step) and the failure shows the symptom. `scenarios: "all"` is allowed only for `join-race` entries, and two join races may not cover the same place. Because the race is random, a pass without occurrences is a normal pass, and only the pin binding retires the entry.
- When a pinned artifact no longer has the bound version, the entry is void and the scenarios are judged normally again, and `npm run test` fails until the entry is rebound to the new pin or removed.
- With `--retry-failed`, a failure the symptom does not match is retried; when the retry then fails with the known breakage, the result is still a failure with the first attempt's reason.

| Id | Where | Symptom |
|---|---|---|
| `neoforge-26-4-vanilla-filter-race` | every scenario on `standalone` and `remote`, `neoforge-26.4` line (NeoForge 26.4.0.34-beta), `join-race` with 5 retries | about a third of quick vanilla joins are refused with `Network Protocol Error` in configuration, and the server logs `Duplicate handler name: neoforge:vanilla_filter` or a `NoSuchElementException` from `NetworkFilters.cleanIfNecessary`, with or without modl installed |
| `bungeecord-paper-brand` | `network-members`, `member-reload-resyncs-freeze`, `voice-mute`, and `wrong-member-key` on `network-bungee`, `latest` line (BungeeCord build 2118, Paper 26.4 build 66) | Paper logs `Couldn't handle custom payload on channel minecraft:brand` with `IllegalStateException: Brand already set to vanilla` when BungeeCord forwards the brand after a server switch, and drops the player; modl never touches the brand |

## Seed data for the dev backend

```bash
npm run seed                            # 30 days of history ending now, installed as dev/.data (dev/server.sh stopped)
npm run seed -- --replace               # the same, moving the existing dev/.data to .seed/dev-backups/ first
npm run seed -- --live                  # add the sample data to the running dev backend at the current time
```

`npm run seed` plays the dataset of `src/seed/dataset.ts` (the example player byteful and 40 seed players with logins and shared addresses for alt links, chat logs, manual and severity punishments issued by the console, player notes, tickets, staff replies, an appeal, and two automod tickets) through the real API over the 30 days before now, against `dist/modl-server-<v>.jar` under the screenshot pipeline's faked clock (compose project `modl-shots-<checkout>`, so not while `npm run shots` or `npm run serve` runs; it needs Docker and `./gradlew dist`), and installs the resulting SQLite database and storage (with its `.meta` records) as `dev/.data`, so first joins, punishments, tickets, and charts spread over a month and continue at real time when `dev/server.sh` starts. It refuses while anything listens on port 18080 and while `dev/.data` holds data, unless `--replace` is given, which moves that data to `.seed/dev-backups/<time>/` (the newest 3 are kept). The seeded instance is set up with the owner `owner@modl.test` (sign in at `http://localhost:3000` with the email code the `dev/server.sh` log prints) and its own API key, so a Minecraft server connected to the previous dev data needs the new key. `--live` keeps the old behavior: it posts the minecraft API part of the dataset to the running backend with every timestamp at the current time; the API key is read from `dev/.data/database/modl.db` with `sqlite3`; set `MODL_SEED_URL` and `MODL_SEED_API_KEY` for another backend (both are refused without `--live`). A rerun with `--live` adds more punishments, notes, and tickets.

## Wiki videos

`npm run cli -- video <id...|all>` records the tutorial videos of the wiki and the release teaser:

| id | Wiki page | Topology |
|---|---|---|
| `paper-install` | Single-Server | standalone |
| `velocity-network` | Proxy-Network | network |
| `link-account` | First-Run (Link your Minecraft account) | standalone |
| `report-to-replay` | Commands (From report to punishment) | standalone |
| `import-plugins` | Migrating-from-Other-Plugins | standalone |
| `staff-team` | Permissions (Staff team) | standalone |
| `public-pages` | Customizing-the-Public-Pages | standalone |
| `voice-mutes` | Voice-Chat (Voice mutes) | standalone with Simple Voice Chat |
| `voice-evidence` | Voice-Chat (Evidence) | standalone with Simple Voice Chat |
| `teaser-v3` | none | network |

`voice-mutes` and `voice-evidence` are not recorded yet and not in the wiki.

Each video boots its topology fresh with `--defer-setup` on the `latest` line, claims and sets up the panel through the real UI with Playwright, renders the console and file scenes from the real server logs and plugin folder, films the in-game parts of `report-to-replay` and `link-account` in a real Minecraft client, then tears the topology down (like `scenario --down`, this removes the harness runtime data). It refuses to start while a topology is up. `import-plugins` needs the LiteBans fixture (`npm run fixture:litebans`). Player names in narration, labels, and seeded data are Steve and Alex, apart from the real client's own name.

- Needs Chromium for `playwright-core` (`npx playwright-core install chromium-headless-shell`) and ffmpeg with libx264 (without it, the pinned `linuxserver/ffmpeg` image runs through Docker).
- Step labels are checked word for word against the wiki before anything boots; at most 6 words each.
- Output: `reports/video/<id>.mp4` (H.264, 1920x1080, 30 fps, at most 9.5 MB; 90 s, or 150 s when narrated) and `reports/video/<id>-sheet-NN.png` (one frame every 1.5 seconds).
- Narrated videos get spoken narration, background music, and step captions at the bottom, all generated by the recorder. Every narration clip is levelled to the same loudness with one linear gain (no dynamic normalization; at most 1 LU apart), the music bed is levelled to a steady -19 LUFS and ducked by a fixed 11 dB under speech with 250 ms ramps (held across pauses under 1.5 s), and the final mix is normalized linearly. A mix check measures 3 s short-term loudness on the final mix and fails the recording when a window leaves -21 to -13 LUFS or the true peak passes -1.5 dBTP; the window table and momentary jumps above 6 LU are in the video report (`audioQa`). The voice comes from Kyutai Pocket TTS, run locally on the CPU through `uv` (`uvx`) with the package, model, and voice pinned and cached under `.cache/video-tts/` (about 2.5 GB on first use); generated clips are cached there too, so re-recording reuses them. `npm run cli -- video-voices` renders voice samples to `reports/video/voice-samples/`. The music source and licence, and the voice and model sources, are in the manifest.
- The teaser (`teaser-v3`) has no voice and no captions. It captures panel footage at twice the output resolution, then composes every frame in Chromium (`src/video/teaser/`: 3D tilt and zoom, console, folder, game, and list shots) for two cuts: `teaser-v3.mp4` (1920x1080) and `teaser-v3-vertical.mp4` (1080x1920, each shot re-framed around its focus: the crop starts at the focus's content, never cuts a text line seen in any kept frame of the footage, and widens toward the full frame when no narrower crop qualifies; footage with text drawn on a canvas, such as the replay viewer, is never cropped). Its music is the Minecraft soundtrack (C418 "Sweden" into Lena Raine "Pigstep"), downloaded from Mojang's asset servers and pinned by sha256 under `.cache/video-music/`; the beats are detected in the harness (`src/video/audio/beats.ts`) and every cut after the drop lands on the fitted beat grid. The report lists each cut's offset from its beat.
- `src/video/manifest.json` records each video's title, wiki page, modl version, duration, size, and sha256. Upload a new recording as a GitHub attachment and put its URL into the page's `<video src=... controls>` (`muted` for videos without sound).
- Narration voice generated with Kyutai Pocket TTS (model weights CC BY 4.0).
- Re-record when a screen, console line, or wiki step that a video shows changes.

Real-client videos (`report-to-replay`, `link-account`; `realClient` in the video definition, narrated standalone videos only) film your own Minecraft client on macOS:

- Start the client from Prism Launcher before `video` and keep only one open. Before anything boots, the command checks that the client runs, that `cliclick` (Homebrew) and the host ffmpeg with avfoundation and `h264_videotoolbox` are there, and that the client's `options.txt` keeps the defaults the clicks rely on (`chatLinks` and `chatLinksPrompt` on, chat scale 1.0 and line spacing 0, chat on `t` and commands on `/`).
- The video boots its server with `--real-client` (ViaVersion and ViaBackwards on the standalone Paper), then logs `waiting for <name> to join localhost:25700 ...` and waits up to 20 minutes: join with Multiplayer > Direct Connection > `localhost:25700` > Join Server. The player name comes from the client log.
- The window is moved to 150,60 and sized to a 1500 point wide game area with the captioned stage's aspect, then brought to the front; leave it there and do not touch the mouse or keyboard while a take records. Every key, typed character, move, and click first checks that the game is the frontmost app and that the window has not moved, and stops otherwise; menus left open (the pause menu after a focus change) are closed with Escape before a take starts.
- Input: `cliclick` moves and clicks the mouse, only inside the game area; keys go through System Events (Escape, Return, `t`, `/`, and typed text; never a function key; the key codes assume a US layout). Each report menu click waits until the next menu is on screen, and the chat link is clicked only while it is the newest chat line. The terminal needs Accessibility and Screen Recording access.
- Recording: the host ffmpeg captures `Capture screen 0` through avfoundation, cropped to the game area at the screen's pixel scale (at most 300 s per take); frames are extracted at 30 fps and padded to the captioned stage, and narration and captions are timed from the first recorded frame. A take fails at once when the recording stops.
- `link-account` copies the `/modl panel` sign-in link with the client's Copy to Clipboard button and accepts it only for this panel's address; the previous clipboard text is restored afterwards (non-text clipboard contents are not kept). The ticket ID in `report-to-replay` is read from the client's chat log (`logs/latest.log`).
- When a real-client video fails, the game screenshots it took are kept in `reports/video/work/<id>/failure/game-window/`.

## MCP server

`src/mcp.ts` exposes the harness over stdio as `modl-minecraft`. Register it from the repository root:

```bash
claude mcp add modl-minecraft -- npm --prefix testing run --silent mcp
```

Tools: `mc_doctor`, `mc_lines`, `mc_status`, `mc_up`, `mc_down`, `mc_server` (restart, stop, start, kill), `mc_console`, `mc_rcon`, `mc_logs`, `mc_mark`, `mc_errors`, `mc_audit`, `mc_bot_join`, `mc_bot_quit`, `mc_bot_list`, `mc_chat`, `mc_run_command`, `mc_recent_chat`, `mc_open_menu`, `mc_read_window`, `mc_click_slot`, `mc_close_window`, `mc_bot_status`, `mc_players`, `mc_scoreboard`, `mc_wander`, `mc_offline_uuid`, `modl_instance`, `modl_login`, `modl_setup_code`, `modl_api`, `modl_link_code`, `mc_connect`, `mc_scenarios`, `mc_scenario`.

## Layout

```
testing/
  docker/run.sh, console.sh   container entrypoint (stdin FIFO console) and console writer
  src/cli.ts                  CLI
  src/mcp.ts                  MCP server
  src/botd.ts                 bot daemon behind the CLI bot commands
  src/lib/                    artifacts, docker, topologies, consoles and logs, console policy, panel client, bots
  src/lib/contract/           product contract the harness relies on: console lines, commands, endpoints
  src/lib/panel/setup-choices.ts  setup steps and the choices the harness makes in the wizard (part of the screenshot dataset key)
  src/scenarios/              scenario framework and scenarios, known-breakage judging
  src/matrix/                 matrix planning, scheduling, capacity, job runs, and summaries
  known-breakages.json        third-party failures counted apart (see Known breakages)
  fixtures/litebans/          LiteBans stand-in plugin, a standalone Gradle build on the repository's build-logic
  fixtures/hosted-import/     raw BSON audit line for hosted-import and GenerateBsonLines.java, which writes it and the backend hosted-import goldens
  src/devnet/                 the permanent dev network (npm run dev)
  src/video/                  wiki video recorder: studio (screencast, cursor, and labels), footage (real client window and screen recording), scenes, scripts per video, ffmpeg composer, manifest
  .cache/                     pinned server jars, the pre-patched Paper bundle, and the console leak index
  runtime/                    state, and per topology and line the compose file and server directories
  reports/                    scenario reports and archived console logs
  .dev/                       the dev network: state, compose file, server folders (worlds, plugins, panel data)
```

`fixtures/hosted-import/GenerateBsonLines.java` writes `backend/src/test/resources/golden/hosted-import/form-a.ndjson`, `form-b.ndjson`, `form-b-only.ndjson`, and `fixtures/hosted-import/form-b-audit.ndjson`. Run it from `selfhost/` with Java 21 or newer and `org.mongodb:bson` 5.6.1 (later versions write `form-a.ndjson` differently, for example `1.5E+20` for `1.5E20`), then check that `git diff` shows only the intended change and run the golden test:

```sh
curl -fsSLo /tmp/bson-5.6.1.jar https://repo1.maven.org/maven2/org/mongodb/bson/5.6.1/bson-5.6.1.jar
java -cp /tmp/bson-5.6.1.jar testing/fixtures/hosted-import/GenerateBsonLines.java .
./gradlew :backend:test -Pmodl.skipPanel=true --tests 'gg.modl.backend.hostedimport.archive.OrgBsonGoldenTest'
```

`npm run check` (type-check, ESLint, and the unit tests) is the gate for changes here. Its tests also read the wiki (console lines, platform versions, test targets, and more), so CI and verify run this gate for every wiki change. Unit tests are `src/**/*.test.ts` files beside the code they test, run by `npm run test` (`node --test` through tsx) and part of `npm run check`.
