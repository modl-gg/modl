import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { isDeepStrictEqual } from "node:util";
import { gunzipSync } from "node:zlib";
import { ReplayEquipmentSlot, type ReplayEntitySnapshot } from "@proto/modl/v1/replay_format_pb";
import type { TestBot } from "../../lib/bot/bot";
import {
  ConsoleCommands,
  DataDirectories,
  Endpoints,
  PlayerCommands,
  REPLAY_FILE_MAGIC,
  ReplayErrors,
  ReplayRecordingMessages,
  MEDIA_KIND_REPLAY,
  MediaShareExpiries,
  RECORD_EVERY_PLAYER,
} from "../../lib/contract/contract";
import { apiErrorCode, HttpStatus, jsonArray, jsonField, jsonString, type HttpSession } from "../../lib/panel/http";
import { REPORTS_DIR } from "../../lib/paths";
import { biomeAt, blockAtEnd, parseReplay, printable, stringAt, type ParsedReplay, type TimedEvent } from "./replay-file";
import { SECTION_BLOCKS_PER_AXIS } from "./replay-limits";
import { SETUP_REPLAY_CHOICE } from "../../lib/panel/setup-choices";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { dataHost } from "../../lib/topology/index";
import { offlineUuid } from "../../lib/util";
import { notOnMods } from "../framework/applicability";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { awaitPosition } from "../staff/movement-support";
import { memberNames, proxyLocation } from "../network-support";
import { replayScene, type ReplayScene } from "./replay-scene";
import { awaitFeatures, type CapturedReplay, captureReplayOf, recordEveryPlayer } from "./replay-support";
import { awaitVisibility } from "../staff/staff-mode-support";

const CHAT_LINE = "replay harness hello";
const SHARE_VIEW_FLUSH_TIMEOUT_MS = 90_000;
const RCON_ATTEMPTS = 3;
const REPLAY_HEAD_BYTES = REPLAY_FILE_MAGIC.length + Uint16Array.BYTES_PER_ELEMENT;
const MOVED_ITEM = "gold_ingot";
const SELECTED_SLOT = 36;
const INVENTORY_READ_MS = 1000;
const SECOND_RECORDING_WITHIN_MS = 30_000;
const PAIR_RECORDING_MS = 5000;
const NARROW_RADIUS_BLOCKS = 16;
const WALK_PAST_RADIUS_BLOCKS = 40;
const PLACED = { x: 20, z: 2 };
const SCENE_ENTITY_TYPES = ["minecraft:zombie", "minecraft:creeper", "minecraft:pig", "minecraft:sheep", "minecraft:item", "minecraft:player"];
const ON_DEMAND_MEMBER = "survival";
const ON_DEMAND_TOPOLOGIES: readonly string[] = ["standalone", "network", "remote"];
const RECORDING_REPLY_TIMEOUT_MS = 20_000;
const HUB_ROUTE_ATTEMPTS = 10;
const ROUTE_NOT_READY = "is not connected to modl.";
const ON_DEMAND_ONLY = { ...RECORD_EVERY_PLAYER, recordEveryPlayer: false, recordOnAnticheatFlag: false };
const NOT_AVAILABLE_TEXT = "Replay recording is not available";
const NOT_AVAILABLE = new RegExp(NOT_AVAILABLE_TEXT);

export const replay = defineScenario({
  name: "replay",
  description: "a recorded player sees the reference scene, another player, mobs, items, block changes, and chat; the captured file holds them with names and properties; a share link opens it logged out, without its chat, until it is revoked and no storage URL serves it; on standalone, network, and remote the panel switches replays off and on live, the recording is started on demand with /replay record (auto-record and record-on-flag off) and ended with /replay stop, and two players beside each other whose recordings start within 30 seconds, or together when the panel turns on recording for every player, both have their world, also where one of them goes afterwards",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  unsupportedBy: notOnMods("the mods have no replay recorder; mod-replays-unavailable checks that they report replays as unavailable"),
  async run(t: ScenarioContext) {
    const onDemand = ON_DEMAND_TOPOLOGIES.includes(t.topology);
    const server = onDemand ? onDemandServer(t) : sceneServer(t);
    await t.step(`the panel turns replays on for every player and ${server} reports them active`, async () => {
      await recordEveryPlayer(t, server);
    }, { timeoutMs: 60_000 });
    try {
      await recordScene(t, server, onDemand);
    } finally {
      await t.step("replays are off again as the setup wizard left them", async () => {
        await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, ...SETUP_REPLAY_CHOICE });
      });
    }
  },
});

async function recordScene(t: ScenarioContext, server: string, onDemand: boolean): Promise<void> {
  const scene = replayScene(t.env.state.options.line);
  const rcon = async (command: string): Promise<string> => rconWithRetry(t, server, command);
  const target = t.playerName("Rec");
  const walker = t.playerName("Walk");

  await t.step("the scene player joins and the reference scene is built", async () => {
    const armored = await joinOn(t, "Armored", server);
    await rcon(`tp Armored 7.5 ${String(scene.baseY + 1)} 25.5`);
    await t.sleep(3000);
    for (const command of scene.commands) await rcon(command);
    for (const command of scene.playerCommands) await rcon(command);
    for (const item of scene.outfit) await rcon(`give Armored ${item}`);
    await armored.wear(scene.outfit);
  }, { timeoutMs: 180_000 });

  const recordedBot = await t.step("the recorded player joins and looks at the scene", async () => {
    const recorded = await joinOn(t, target, server);
    await rcon(`tp ${target} 7.5 ${String(scene.baseY)} 34.5 180 20`);
    await awaitPosition(t, recorded, 7.5, 34.5);
    await rcon(`give ${target} diamond 3`);
    return recorded;
  });

  if (onDemand) {
    await t.step("the panel switches replays off and back on for on-demand recording without a restart", async () => {
      await t.instance.updateReplaySettings({ ...ON_DEMAND_ONLY, enabled: false });
      const refused = await awaitRecordingAnswer(t, ConsoleCommands.replayRecord(target), NOT_AVAILABLE);
      t.check("with replays off a recording is refused", refused.includes(NOT_AVAILABLE_TEXT), refused);
      const off = await awaitFeatures(t, server, (features) => jsonField(features, "replaysActive") !== true);
      t.check("the server reports replays inactive", jsonField(off, "replaysActive") !== true, off);
      await t.instance.updateReplaySettings(ON_DEMAND_ONLY);
      const on = await awaitFeatures(t, server, (features) => jsonField(features, "replaysActive") === true);
      t.check("the server reports replays active and supported", jsonField(on, "replaysSupported") === true, on);
      t.check("the server lists no anticheat hook while the integration is off", jsonField(on, "anticheatIntegrationActive") !== true, on);
    }, { timeoutMs: 120_000 });

    await t.step("staff start recording the player from the console and the status names the request", async () => {
      const before = await recordingCommand(t, ConsoleCommands.replayStatus(target), ReplayRecordingMessages.notRecording(target));
      t.check("nothing records the player before the request", ReplayRecordingMessages.notRecording(target).test(before), before);
      const started = await recordingCommand(t, ConsoleCommands.replayRecord(target), ReplayRecordingMessages.started(target));
      t.check("the console confirms the recording", ReplayRecordingMessages.started(target).test(started), started);
      const status = await t.consoleExpect(ConsoleCommands.replayStatus(target), ReplayRecordingMessages.memory,
        { timeoutMs: RECORDING_REPLY_TIMEOUT_MS });
      const recording = status.lines.map((line) => ReplayRecordingMessages.recording(target).exec(line)).find((match) => match !== null);
      t.check("the status shows the player recorded on request", recording?.[1] === ReplayRecordingMessages.staffOrigin, status.lines);
      t.check("the status shows the replay memory in use", status.matched !== null, status.matched);
    }, { timeoutMs: 120_000 });
  }

  await t.step("another player walks into view, chats, and the world changes", async () => {
    const second = await joinOn(t, walker, server);
    await rcon(`tp ${walker} 14.5 ${String(scene.baseY)} 32.5 180 0`);
    await awaitPosition(t, second, 14.5, 32.5);
    t.require(await awaitVisibility(recordedBot, walker, true), `${target} never saw ${walker}`);
    second.chat(CHAT_LINE);
    await second.wander(3000);
    await rcon(scene.legacy
      ? `summon Zombie 30.5 ${String(scene.baseY)} 20.5 {NoAI:1,PersistenceRequired:1}`
      : `summon zombie 30.5 ${String(scene.baseY)} 20.5 {NoAI:1b,PersistenceRequired:1b}`);
    await rcon(scene.item(18.5, scene.baseY, 30.5, "emerald"));
    await rcon(`setblock ${String(PLACED.x)} ${String(scene.baseY)} ${String(PLACED.z)} stone`);
    await t.sleep(1000);
    await rcon(`setblock ${String(PLACED.x)} ${String(scene.baseY)} ${String(PLACED.z)} air`);
    await t.sleep(2500);
  });

  await t.step("the recorded player moves an item into the selected slot in the inventory", async () => {
    await rcon(`give ${target} ${MOVED_ITEM} 2`);
    await recordedBot.moveItem(MOVED_ITEM, SELECTED_SLOT);
    await t.sleep(INVENTORY_READ_MS);
  });

  const captured = await t.step("the replay is captured and holds the scene", async () => {
    const result = await captureReplayOf(t, target);
    keepFixture(t, result, "overworld");
    assertScene(t, scene, result.replay, target, walker);
    return result;
  }, { timeoutMs: 180_000 });
  t.evidence("overworld replay", { id: captured.id, bytes: captured.file.length });

  const link = await t.step("a share link opens the replay without its chat, logged out", async () => openShareLink(t, captured, target));

  if (dataHost(t.env.state.options) === "embedded") {
    await t.step("no storage URL serves a replay file", async () => {
      const key = storedReplayKey(t, captured);
      t.require(key !== null, "the captured replay was not found in the storage folder of the panel host");
      const result = await t.instance.anonymousSession().bytes(Endpoints.storageObject(key));
      t.check("the storage URL of the replay answers 404", result.status === HttpStatus.notFound, { key, status: result.status });
    });
  }

  if (!scene.legacy) {
    await t.step("a nether run is recorded with the nether height", async () => {
      const switches = recordedBot.serverSwitches;
      await rcon(`gamemode spectator ${target}`);
      await rcon(`execute in minecraft:the_nether run tp ${target} 0.5 100 0.5`);
      await recordedBot.awaitServerSwitch(switches);
      const result = await captureReplayOf(t, target);
      keepFixture(t, result, "nether");
      const dimensions = [result.replay.header.dimension, ...result.replay.events.flatMap(({ event }) =>
        event.event.case === "dimensionChange" ? [event.event.value.dimension] : [])];
      const nether = dimensions.find((dimension) => dimension?.key === "minecraft:the_nether");
      t.check("the nether is recorded as a world of its own", nether !== undefined, printable(dimensions));
      t.check("the nether starts at y 0 and is 256 blocks high", nether?.minY === 0 && nether.height === 256, printable(nether));
    }, { timeoutMs: 180_000 });
  }

  if (onDemand) {
    await t.step("staff stop the recording they started and the player is no longer recorded", async () => {
      const stopped = await recordingCommand(t, ConsoleCommands.replayStop(target), ReplayRecordingMessages.stopped(target));
      t.check("the console confirms the recording ended", ReplayRecordingMessages.stopped(target).test(stopped), stopped);
      const after = await recordingCommand(t, ConsoleCommands.replayStatus(target), ReplayRecordingMessages.notRecording(target));
      t.check("the status shows the player is no longer recorded", ReplayRecordingMessages.notRecording(target).test(after), after);
    }, { timeoutMs: 120_000 });

    await t.step("two players beside each other, recorded shortly after one another, both have the world around them", async () => {
      await recordPair(t, ["Armored", walker]);
    }, { timeoutMs: 300_000 });

    await t.step("two players already online when the panel turns on recording for every player both have the world around them, also past the radius", async () => {
      await t.instance.updateReplaySettings({ ...ON_DEMAND_ONLY, recordEveryPlayer: true, radiusBlocks: NARROW_RADIUS_BLOCKS });
      for (const player of ["Armored", walker]) {
        const recording = ReplayRecordingMessages.recording(player);
        const status = await awaitRecordingAnswer(t, ConsoleCommands.replayStatus(player), recording);
        t.require(recording.test(status), `${player} is not recorded: ${status}`);
      }
      await t.sleep(PAIR_RECORDING_MS);
      for (const player of ["Armored", walker]) await checkOwnChunk(t, player);
      const bot = await t.bot(walker);
      const { position } = bot.status();
      t.require(position !== null, `${walker} has no position`);
      const x = Math.floor(position.x) + WALK_PAST_RADIUS_BLOCKS + 0.5;
      const z = Math.floor(position.z) + 0.5;
      await rcon(`tp ${walker} ${String(x)} ${String(scene.baseY)} ${String(z)}`);
      await awaitPosition(t, bot, x, z);
      await t.sleep(PAIR_RECORDING_MS);
      await checkOwnChunk(t, walker);
    }, { timeoutMs: 300_000 });
  }

  await t.step("the share link counted one view and answers 404 once it is revoked", async () => {
    await checkViewsAndRevoke(t, captured, link);
  }, { timeoutMs: 150_000 });
}

async function recordingCommand(t: ScenarioContext, command: string, success: RegExp): Promise<string> {
  for (let attempt = 1; ; attempt++) {
    const result = await t.consoleExpect(command, ReplayRecordingMessages.answer, { timeoutMs: RECORDING_REPLY_TIMEOUT_MS });
    const line = result.matched ?? "";
    if (success.test(line) || !line.includes(ROUTE_NOT_READY) || attempt >= HUB_ROUTE_ATTEMPTS) return line;
    await t.sleep(1000);
  }
}

async function recordPair(t: ScenarioContext, players: readonly string[]): Promise<void> {
  const firstStart = Date.now();
  for (const player of players) {
    const started = await recordingCommand(t, ConsoleCommands.replayRecord(player), ReplayRecordingMessages.started(player));
    t.require(ReplayRecordingMessages.started(player).test(started), `the recording of ${player} did not start: ${started}`);
  }
  const startedWithinMs = Date.now() - firstStart;
  t.require(startedWithinMs < SECOND_RECORDING_WITHIN_MS, `the recordings started ${String(startedWithinMs)}ms apart`);
  await t.sleep(PAIR_RECORDING_MS);
  for (const player of players) {
    await checkOwnChunk(t, player);
    const stopped = await recordingCommand(t, ConsoleCommands.replayStop(player), ReplayRecordingMessages.stopped(player));
    t.check(`the recording of ${player} ended`, ReplayRecordingMessages.stopped(player).test(stopped), stopped);
  }
}

async function checkOwnChunk(t: ScenarioContext, player: string): Promise<void> {
  const { position } = (await t.bot(player)).status();
  t.require(position !== null, `${player} has no position`);
  const { replay: recorded } = await captureReplayOf(t, player);
  t.check(`the replay of ${player} holds the chunk they stand in`, holdsChunkOf(recorded, position), { position, sections: recorded.sections.size });
}

function holdsChunkOf(file: ParsedReplay, position: { x: number; z: number }): boolean {
  const chunkX = Math.floor(position.x / SECTION_BLOCKS_PER_AXIS);
  const chunkZ = Math.floor(position.z / SECTION_BLOCKS_PER_AXIS);
  return [...file.sections.values()].some((section) => section.x === chunkX && section.z === chunkZ);
}

async function awaitRecordingAnswer(t: ScenarioContext, command: string, expected: RegExp): Promise<string> {
  const deadline = Date.now() + RECORDING_REPLY_TIMEOUT_MS;
  let line = "";
  while (Date.now() < deadline) {
    line = await recordingCommand(t, command, expected);
    if (expected.test(line)) return line;
    await t.sleep(1000);
  }
  return line;
}

async function awaitShareViews(t: ScenarioContext, replayId: string, shareId: string): Promise<number> {
  const deadline = Date.now() + SHARE_VIEW_FLUSH_TIMEOUT_MS;
  let views = 0;
  while (Date.now() < deadline) {
    const listed = await t.instance.apiWithCredentials(Endpoints.replayShares(replayId));
    const share = jsonArray(listed.json, "shares").find((candidate) => jsonString(candidate, "id") === shareId);
    views = Number(jsonField(share, "viewCount") ?? 0);
    if (views > 0) return views;
    await t.sleep(2000);
  }
  return views;
}

interface OpenedShareLink {
  token: string;
  shareId: string;
  fileUrl: string;
  visitor: HttpSession;
}

async function openShareLink(t: ScenarioContext, captured: CapturedReplay, target: string): Promise<OpenedShareLink> {
  const created = await t.instance.apiWithCredentials(Endpoints.replayShares(captured.id),
    { method: "POST", json: { kind: MEDIA_KIND_REPLAY, expiry: MediaShareExpiries.sevenDays } });
  t.require(created.status === HttpStatus.ok, `creating a share link answered ${String(created.status)}: ${created.text}`);
  const token = jsonString(created.json, "token");
  const shareId = jsonString(jsonField(created.json, "share"), "id");
  t.require(token !== null && shareId !== null, "the share link answer has no token or id");
  t.check("the link opens the public replay page", jsonString(created.json, "url")?.endsWith(`/replay/${token}`) === true, jsonString(created.json, "url"));

  const visitor = t.instance.anonymousSession();
  const metadata = await visitor.request(Endpoints.sharedReplay(token), { auth: "none" });
  t.require(metadata.status === HttpStatus.ok, `the shared replay answered ${String(metadata.status)} logged out`);
  t.check("the shared replay names the player and nothing internal", jsonString(metadata.json, "targetName") === target
    && jsonField(metadata.json, "replayId") === undefined && jsonField(metadata.json, "targetUuid") === undefined, metadata.json);
  const fileUrl = jsonString(metadata.json, "fileUrl");
  t.require(fileUrl !== null, "the shared replay has no file URL");
  const file = await visitor.bytes(fileUrl);
  t.require(file.status === HttpStatus.ok, `the shared file answered ${String(file.status)}`);
  t.check("the shared file is never cached", file.cacheControl.includes("no-store"), file.cacheControl);
  t.check("the shared replay names the size of the shared file", Number(jsonField(metadata.json, "fileSize") ?? 0) === file.body.length,
    { fileSize: jsonField(metadata.json, "fileSize"), bytes: file.body.length });
  checkSharedScene(t, captured.replay, file.body);
  const staffFile = await t.instance.bytesWithCredentials(captured.replayUrl);
  t.check("staff still get the captured replay with its chat", staffFile.status === HttpStatus.ok && staffFile.body.equals(captured.file),
    { status: staffFile.status, bytes: staffFile.body.length });

  const reopened = await visitor.request(Endpoints.sharedReplay(token), { auth: "none" });
  t.require(reopened.status === HttpStatus.ok, `reopening the shared replay answered ${String(reopened.status)}`);
  return { token, shareId, fileUrl, visitor };
}

async function checkViewsAndRevoke(t: ScenarioContext, captured: CapturedReplay, { token, shareId, fileUrl, visitor }: OpenedShareLink): Promise<void> {
  const views = await awaitShareViews(t, captured.id, shareId);
  t.check("opening the link counts one view per visitor, downloads count none", views === 1, views);

  const revoked = await t.instance.apiWithCredentials(Endpoints.replayShare(captured.id, shareId), { method: "DELETE" });
  t.require(revoked.status === HttpStatus.ok, `revoking the link answered ${String(revoked.status)}`);
  const gone = await visitor.request(Endpoints.sharedReplay(token), { auth: "none" });
  t.check("a revoked link answers 404 with one code", gone.status === HttpStatus.notFound && apiErrorCode(gone) === ReplayErrors.shareNotFound,
    { status: gone.status, code: apiErrorCode(gone) });
  const goneFile = await visitor.bytes(fileUrl);
  t.check("a revoked link serves no file", goneFile.status === HttpStatus.notFound, goneFile.status);
}

function isChat({ event }: TimedEvent): boolean {
  return event.event.case === "chat";
}

function kindAtTime({ timeMs, event }: TimedEvent): string {
  return `${String(timeMs)} ${event.event.case ?? "unknown"}`;
}

function checkSharedScene(t: ScenarioContext, captured: ParsedReplay, file: Buffer): void {
  const shared = parseReplay(file);
  t.check("the shared file names the recorded player", shared.header.targetName === captured.header.targetName, printable(shared.header));
  t.check("the shared file holds the whole world of the captured replay", shared.sections.size > 0 && shared.sections.size === captured.sections.size,
    { shared: shared.sections.size, captured: captured.sections.size });
  const kept = captured.events.filter((event) => !isChat(event));
  t.check("the shared file holds every other event at its time", isDeepStrictEqual(shared.events.map(kindAtTime), kept.map(kindAtTime)),
    { shared: shared.events.length, kept: kept.length });
  t.check("the shared file has no chat event", !shared.events.some(isChat));
  t.check("the chat text is nowhere in the shared file", !file.includes(CHAT_LINE) && !gunzipSync(file.subarray(REPLAY_HEAD_BYTES)).includes(CHAT_LINE));
}

function storedReplayKey(t: ScenarioContext, captured: CapturedReplay): string | null {
  const folder = join(t.env.server(t.env.state.dataServer).dataDir, DataDirectories.plugin, "storage", "modl_instance", "replays");
  if (!existsSync(folder)) return null;
  const stored = readdirSync(folder).find((name) => name.endsWith(".modlreplay") && readFileSync(join(folder, name)).equals(captured.file));
  return stored === undefined ? null : `modl_instance/replays/${stored}`;
}

async function joinOn(t: ScenarioContext, name: string, server: string): Promise<TestBot> {
  const bot = await t.bot(name);
  if (t.topology !== "network" || (await proxyLocation(t, name)) === server) return bot;
  const switches = bot.serverSwitches;
  bot.chat(PlayerCommands.switchServer(server));
  await bot.awaitServerSwitch(switches);
  t.require((await proxyLocation(t, name)) === server, `the proxy did not place ${name} on ${server}`);
  return bot;
}

function onDemandServer(t: ScenarioContext): string {
  if (t.topology !== "network") return t.coreServer;
  t.require(memberNames(t).includes(ON_DEMAND_MEMBER), `the network has no ${ON_DEMAND_MEMBER} member`);
  return ON_DEMAND_MEMBER;
}

async function rconWithRetry(t: ScenarioContext, server: string, command: string): Promise<string> {
  for (let attempt = 1; ; attempt++) {
    try {
      return await t.env.console(server).rcon(command);
    } catch (error) {
      if (attempt >= RCON_ATTEMPTS) throw error;
      await t.sleep(300);
    }
  }
}

function sceneServer(t: ScenarioContext): string {
  const members = memberNames(t);
  return members[0] ?? t.coreServer;
}

function keepFixture(t: ScenarioContext, result: CapturedReplay, label: string): void {
  const directory = join(REPORTS_DIR, "replays");
  mkdirSync(directory, { recursive: true });
  const file = join(directory, `${t.env.state.options.line}--${t.topology}--${label}.modlreplay`);
  writeFileSync(file, result.file);
  t.evidence(`${label} replay file`, { file });
}

function assertScene(t: ScenarioContext, scene: ReplayScene, file: ParsedReplay, target: string, walker: string): void {
  const header = file.header;
  const world = header.dimension?.world ?? 0;
  t.check("the header names the recorded player", header.targetName === target && header.targetUuid === offlineUuid(target), printable(header));
  t.check("the header names the overworld with its height", header.dimension?.key === "minecraft:overworld"
    && header.dimension.minY === scene.minY && header.dimension.height === scene.height, printable(header.dimension));
  t.check("the header carries the Minecraft and protocol versions", header.minecraftVersion.length > 0 && header.protocolVersion > 0, printable(header));

  const mismatches: unknown[] = [];
  for (const expected of scene.blocks) {
    const actual = blockAtEnd(file, world, expected.x, scene.baseY + expected.dy, expected.z);
    const propertiesMatch = Object.entries(expected.properties).every(([key, value]) => actual.properties[key] === value);
    if (actual.name !== expected.name || !propertiesMatch) mismatches.push({ at: [expected.x, scene.baseY + expected.dy, expected.z], expected, actual });
  }
  t.check("every scene block has its name and properties", mismatches.length === 0, mismatches);

  const biomes = scene.biomes.map((expected) => ({ expected, actual: biomeAt(file, world, expected.x, scene.baseY + expected.dy, expected.z) }));
  t.check("the scene biomes are recorded where the scene sets them", biomes.every(({ expected, actual }) => actual === expected.name), biomes);

  const entities = sceneEntities(file);
  const types = new Set(entities.map((entity) => stringAt(file, entity.type)));
  t.check("the scene mobs, items and players are recorded", SCENE_ENTITY_TYPES.every((type) => types.has(type)), [...types]);
  const worn = wornItems(file, offlineUuid("Armored"));
  t.check("the armored player wears the diamond helmet", worn.get(ReplayEquipmentSlot.HEAD) === "minecraft:diamond_helmet",
    [...worn].map(([slot, item]) => ({ slot, item })));

  const players = new Set(playerNames(file));
  t.check("the player list holds every player with a name", ["Armored", target, walker].every((name) => players.has(name)), [...players]);

  const walkerUuid = offlineUuid(walker);
  const walkerSpawn = file.events.find(({ event }) => event.event.case === "entitySpawn" && event.event.value.entity?.uuid === walkerUuid);
  t.check("the second player spawns after the recording started", walkerSpawn !== undefined && walkerSpawn.timeMs > 0, walkerSpawn?.timeMs);
  const chat = file.events.find(({ event }) => event.event.case === "chat" && event.event.value.componentJson.includes(CHAT_LINE));
  t.check("the chat line is recorded after the second player spawned", chat !== undefined && walkerSpawn !== undefined && chat.timeMs >= walkerSpawn.timeMs, chat?.timeMs);

  const zombieSpawn = file.events.find(({ event }) => event.event.case === "entitySpawn" && event.event.value.entity !== undefined
    && stringAt(file, event.event.value.entity.type) === "minecraft:zombie");
  t.check("the summoned zombie spawns during the recording", zombieSpawn !== undefined, null);
  const emerald = file.events.some(({ event }) => {
    const content = event.event;
    if (content.case === "entityMetadata") return content.value.metadata?.item !== undefined && stringAt(file, content.value.metadata.item.item) === "minecraft:emerald";
    if (content.case === "entitySpawn") return content.value.entity?.metadata?.item !== undefined && stringAt(file, content.value.entity.metadata.item.item) === "minecraft:emerald";
    return false;
  });
  t.check("the dropped emerald is recorded with its item", emerald, null);

  const changes = file.events.filter(({ event }) => event.event.case === "blockChange"
    && event.event.value.x === PLACED.x && event.event.value.y === scene.baseY && event.event.value.z === PLACED.z)
    .map(({ timeMs, event }) => ({ timeMs, name: event.event.case === "blockChange" ? file.palette[event.event.value.state]?.name : undefined }));
  const placedAt = changes.findIndex((change) => change.name === "minecraft:stone");
  const brokenAt = changes.findIndex((change, index) => index > placedAt && change.name === "minecraft:air");
  t.check("the placed block appears and is then broken, in order", placedAt >= 0 && brokenAt > placedAt, changes);

  const times = file.events.map(({ timeMs }) => timeMs);
  t.check("events are in time order", times.every((time, index) => index === 0 || time >= (times[index - 1] ?? 0)), null);
  const inventory = targetSlots(file);
  t.check("the recorded player's inventory holds the diamonds", inventory.some(({ item }) => item === "minecraft:diamond"), inventory);
  t.check("the item moved by an inventory click is in the selected slot", inventory.some(({ slot, item }) => slot === SELECTED_SLOT && item === `minecraft:${MOVED_ITEM}`), inventory);
}

function targetSlots(file: ParsedReplay): { slot: number; item: string }[] {
  const atEnd = file.keyframes.at(-1)?.target?.inventory ?? [];
  const changed = file.events.flatMap(({ event }) => event.event.case === "targetInventory" ? event.event.value.slots : []);
  return [...atEnd, ...changed].flatMap(({ slot, item }) => (item ? [{ slot, item: stringAt(file, item.item) }] : []));
}

function sceneEntities(file: ParsedReplay): ReplayEntitySnapshot[] {
  const fromKeyframes = file.keyframes.flatMap((keyframe) => keyframe.entities);
  const fromSpawns = file.events.flatMap(({ event }) => event.event.case === "entitySpawn" && event.event.value.entity ? [event.event.value.entity] : []);
  return [...fromKeyframes, ...fromSpawns];
}

function wornItems(file: ParsedReplay, uuid: string): Map<ReplayEquipmentSlot, string | null> {
  const snapshots = sceneEntities(file).filter((entity) => entity.uuid === uuid);
  const entityIds = new Set(snapshots.map((entity) => entity.entityId));
  const updates = file.events.flatMap(({ event }) =>
    event.event.case === "entityEquipment" && entityIds.has(event.event.value.entityId) ? event.event.value.equipment : []);
  return new Map([...snapshots.flatMap((entity) => entity.equipment), ...updates]
    .map((worn) => [worn.slot, worn.item ? stringAt(file, worn.item.item) : null]));
}

function playerNames(file: ParsedReplay): string[] {
  const fromKeyframes = file.keyframes.flatMap((keyframe) => keyframe.players.map((player) => player.name));
  const fromEvents = file.events.flatMap(({ event }) => event.event.case === "playerInfo" && event.event.value.player ? [event.event.value.player.name] : []);
  return [...fromKeyframes, ...fromEvents];
}
