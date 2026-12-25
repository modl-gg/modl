import { randomInt } from "node:crypto";
import { JoinRefusedError, type TestBot, type WindowSlot } from "../lib/bots/bot";
import { botDaemonStatus } from "../lib/bots/daemon-client";
import { cancellable } from "../lib/cancellation";
import {
  ConsoleCommands,
  ConsolePatterns,
  Endpoints,
  PlayerCommands,
  RECORD_EVERY_PLAYER,
  REPLAY_CAPTURE_FAILED,
  replayCaptured,
  StaffMessages,
} from "../lib/contract";
import { runningProjectContainers } from "../lib/docker";
import type { ScenarioProcesses } from "../lib/host-cpu";
import { HttpStatus, jsonArray, jsonField, jsonString, retryAfterSeconds, type HttpMethod, type HttpResult } from "../lib/http";
import type { Profile, SessionOutcome } from "../lib/instance";
import { decodeJoin, encodeDisconnect, encodeLogin } from "../lib/minecraft-api";
import { isModLine, lineOf } from "../lib/lines";
import { listProxiedServers, type ListedProxiedServer, type ProxiedServerState } from "../lib/server-keys";
import { settings } from "../lib/settings";
import { voiceReloadRefusal } from "../lib/voice/hosts";
import { errorMessage, escapeRegExp, normalizeUuid, offlineUuid, sleep } from "../lib/util";
import { openingTarget, openingTargetAtOrigin, parseReplay, printable, type ParsedReplay } from "../lib/replay-file";
import type { UpOptions } from "../lib/state";
import type { ScenarioContext } from "./framework";

const DEFAULT_RETRY_AFTER_SECONDS = 5;

export async function send(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await t.instance.api(path, { method, json, timeoutMs: 60_000 });
  if (result.status !== HttpStatus.tooManyRequests) return result;
  await sleep((retryAfterSeconds(result) ?? DEFAULT_RETRY_AFTER_SECONDS) * 1000);
  return t.instance.api(path, { method, json, timeoutMs: 60_000 });
}

export async function expectOk(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await send(t, method, path, json);
  t.require(result.status === HttpStatus.ok || result.status === HttpStatus.noContent,
    `${method} ${path} returned ${result.status}: ${result.text.slice(0, 400)}`);
  return result;
}

export function notOnMods(reason: string): (options: Pick<UpOptions, "line">) => string | null {
  return (options) => (isModLine(lineOf(options)) ? reason : null);
}

export function needsMenus(options: Pick<UpOptions, "line">): string | null {
  const missing = lineOf(options).paper.packetEventsMissing;
  return missing === null ? null : `${missing}, so modl answers with text instead of menus; menus-unavailable covers that`;
}

export function reloadUnsupported(options: Pick<UpOptions, "line" | "voice">): string | null {
  return lineOf(options).paper.reloadRefusal ?? voiceReloadRefusal(options);
}

export function serverReloads(t: ScenarioContext): boolean {
  const refusal = reloadUnsupported(t.env.state.options);
  if (refusal === null) return true;
  t.note(refusal);
  return false;
}

export async function scenarioProcesses(t: ScenarioContext, server: string): Promise<ScenarioProcesses> {
  const core = t.env.server(server).container;
  const [containers, daemon] = await Promise.all([runningProjectContainers(t.env.state.project), botDaemonStatus()]);
  return { core, others: containers.filter((name) => name !== core), botPid: daemon.pid ?? null };
}

export async function ownerSession(t: ScenarioContext): Promise<SessionOutcome> {
  const outcome = await t.instance.ensureOwnerSession();
  t.evidence("owner session", { path: outcome.path, email: outcome.profile.email, role: outcome.profile.role });
  t.check("owner session belongs to the owner email", outcome.profile.email.toLowerCase() === t.instance.ownerEmail.toLowerCase(), outcome.profile);
  return outcome;
}

export function isLinkedTo(profile: Profile | null, player: string): boolean {
  return profile !== null && normalizeUuid(profile.minecraftUuid) === normalizeUuid(offlineUuid(player));
}

export async function toggleFreeze(t: ScenarioContext, bot: TestBot, answer: RegExp): Promise<void> {
  const since = bot.lastSeq;
  const command = ConsoleCommands.freeze(bot.username);
  await t.env.console(t.coreServer).send(command);
  const told = await bot.awaitMessage(answer, 10_000, since);
  t.evidence(`console ${t.coreServer}: ${command}`, { told: told.text });
}

const LEFT_TIMEOUT_MS = 15_000;
const DISCONNECT_HANDLERS_MS = 500;

export function leftServer(player: string): RegExp {
  const name = escapeRegExp(player);
  return new RegExp(`(?:^|\\s)(?:${name} lost connection: |\\[connected player\\] ${name} \\([^)]*\\) has disconnected|\\[${name}\\] -> UpstreamBridge has disconnected)`);
}

async function anyOf(waits: readonly Promise<unknown>[]): Promise<void> {
  if (waits.length === 0) return;
  try {
    await Promise.any(waits);
  } catch (error) {
    throw error instanceof AggregateError ? new Error(error.errors.map(errorMessage).join("; ")) : error;
  }
}

export async function awaitOnEntryAndOneMember(entry: () => Promise<unknown>, members: readonly (() => Promise<unknown>)[]): Promise<void> {
  const seen = new AbortController();
  try {
    await cancellable(seen.signal, async () => Promise.all([entry(), anyOf(members.map(async (member) => member()))]));
  } finally {
    seen.abort();
  }
}

export async function quitAndAwaitLeft(t: ScenarioContext, player: string): Promise<void> {
  const left = leftServer(player);
  const watched = async (server: string) => {
    const log = t.env.log(server);
    const since = await log.mark();
    return async () => log.waitFor(left, { since, timeoutMs: LEFT_TIMEOUT_MS });
  };
  const entry = await watched(t.env.state.entryServer);
  const members = await Promise.all(memberNames(t).map(watched));
  t.quitBot(player);
  await awaitOnEntryAndOneMember(entry, members);
  await sleep(DISCONNECT_HANDLERS_MS);
}

const POSITION_TIMEOUT_MS = 10_000;
const POSITION_TOLERANCE_BLOCKS = 1;

export async function awaitPosition(t: ScenarioContext, bot: TestBot, x: number, z: number): Promise<void> {
  const deadline = Date.now() + POSITION_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const at = bot.status().position;
    if (at !== null && Math.hypot(at.x - x, at.z - z) <= POSITION_TOLERANCE_BLOCKS) return;
    await sleep(100);
  }
  t.fail(`${bot.username} did not arrive at ${String(x)}, ${String(z)} within ${String(POSITION_TIMEOUT_MS)}ms (position: ${JSON.stringify(bot.status().position)})`);
}

const LINK_ANSWER = /account/i;

export async function linkOwnerAccount(t: ScenarioContext, bot: TestBot): Promise<Profile> {
  const link = await t.instance.createMinecraftLinkCode();
  t.evidence("link code", { command: link.command, expiresInSeconds: link.expiresInSeconds });
  const replies = await bot.runCommand(PlayerCommands.link(link.code), { expect: LINK_ANSWER, timeoutMs: 30_000 });
  t.evidence("/modl link replies", replies.map((message) => message.text));
  const profile = await t.instance.profile();
  t.require(profile !== null && isLinkedTo(profile, bot.username), `the owner profile is not linked to ${bot.username} after /modl link (profile: ${JSON.stringify(profile)})`);
  return profile;
}

export async function linkedOwnerBot(t: ScenarioContext): Promise<TestBot> {
  await ownerSession(t);
  const name = settings().ownerPlayer;
  const bot = await t.bot(name);
  if (isLinkedTo(await t.instance.profile(), name)) return bot;
  await linkOwnerAccount(t, bot);
  await quitAndAwaitLeft(t, name);
  return t.bot(name);
}

export async function expectJoinRefused(t: ScenarioContext, username: string, timeoutMs = 30_000): Promise<string> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const bot = t.newBot(username);
    try {
      await bot.join();
      bot.quit();
      await sleep(2000);
    } catch (error) {
      if (error instanceof JoinRefusedError) return error.reason;
      throw error;
    }
  }
  return t.fail(`${username} was still allowed to join after ${timeoutMs}ms`);
}

export interface CapturedReplay {
  id: string;
  replayUrl: string;
  fileSize: number;
  file: Buffer;
  replay: ParsedReplay;
}

export async function captureReplay(t: ScenarioContext, bot: TestBot, options: { wanderMs?: number } = {}): Promise<CapturedReplay> {
  await bot.wander(options.wanderMs ?? 10_000);
  return captureReplayOf(t, bot.username);
}

export async function captureReplayOf(t: ScenarioContext, player: string): Promise<CapturedReplay> {
  const outcome = new RegExp(`${replayCaptured(player).source}|${REPLAY_CAPTURE_FAILED.source}`, "i");
  const result = await t.consoleExpect(ConsoleCommands.replayCapture(player), outcome, { timeoutMs: 90_000 });
  t.require(replayCaptured(player).test(result.matched ?? ""), `replay capture failed: ${String(result.matched)}`);
  const linkLine = await t.env.log(t.coreServer).waitFor(ConsolePatterns.replayLink, { since: result.since, timeoutMs: 15_000 });
  const id = ConsolePatterns.replayLink.exec(linkLine.text)?.[1];
  t.require(id, `no replay id in ${linkLine.text}`);
  const anonymous = await t.instance.anonymousSession().request(Endpoints.panelReplay(id), { auth: "none" });
  t.check("replay metadata needs a staff session", anonymous.status === HttpStatus.unauthorized, { status: anonymous.status });
  const metadata = await t.instance.apiWithCredentials(Endpoints.panelReplay(id));
  t.evidence("panel replay metadata", { status: metadata.status, body: metadata.json });
  t.require(metadata.status === HttpStatus.ok, `GET ${Endpoints.panelReplay(id)} returned ${String(metadata.status)}`);
  const replayUrl = jsonString(metadata.json, "replayUrl");
  t.require(replayUrl, "replay metadata has no replayUrl");
  t.check("the replay file is served by the panel route", replayUrl === Endpoints.panelReplayFile(id), replayUrl);
  const anonymousFile = await t.instance.anonymousSession().bytes(replayUrl);
  t.check("the replay file needs a staff session", anonymousFile.status === HttpStatus.unauthorized, { status: anonymousFile.status });
  const download = await t.instance.bytesWithCredentials(replayUrl);
  t.require(download.status === HttpStatus.ok && download.body.length > 0, `the replay file answered ${String(download.status)}`);
  t.check("the replay file is never cached", download.cacheControl.includes("no-store"), download.cacheControl);
  const replay = parseReplay(download.body);
  t.evidence("replay file", {
    url: replayUrl,
    bytes: download.body.length,
    version: replay.header.minecraftVersion,
    dimension: printable(replay.header.dimension),
    durationMs: replay.header.durationMs,
    sections: replay.sections.size,
    palette: replay.palette.length,
    keyframes: replay.keyframes.length,
    events: replay.events.length,
  });
  t.check("replay file is a complete version 5 replay", replay.end !== null, { frames: replay.frameCount });
  t.check("the replay opens with the target where it stands, not at the origin", !openingTargetAtOrigin(replay),
    printable(openingTarget(replay)));
  return { id, replayUrl, fileSize: Number(jsonField(metadata.json, "fileSize") ?? 0), file: download.body, replay };
}

const SETTINGS_APPLY_TIMEOUT_MS = 30_000;

export async function recordEveryPlayer(t: ScenarioContext, server: string): Promise<void> {
  await t.instance.updateReplaySettings(RECORD_EVERY_PLAYER);
  const features = await awaitFeatures(t, server, (reported) => jsonField(reported, "replaysActive") === true);
  t.require(jsonField(features, "replaysActive") === true, `${server} did not report replays active: ${JSON.stringify(features)}`);
}

export async function awaitFeatures(t: ScenarioContext, server: string, wanted: (features: unknown) => boolean): Promise<unknown> {
  const deadline = Date.now() + SETTINGS_APPLY_TIMEOUT_MS;
  let features: unknown = null;
  while (Date.now() < deadline) {
    const result = await t.instance.apiWithCredentials(Endpoints.connectedServers);
    t.require(result.status === HttpStatus.ok, `the connected servers list answered ${String(result.status)}`);
    const entry = jsonArray(result.json, "servers").find((candidate) => jsonString(candidate, "name")?.toLowerCase() === server.toLowerCase()
      && jsonField(candidate, "features") !== undefined);
    features = entry === undefined ? null : jsonField(entry, "features");
    if (features !== null && wanted(features)) return features;
    await t.sleep(1000);
  }
  return features;
}

export async function proxyLocation(t: ScenarioContext, player: string): Promise<string | null> {
  const listed = new RegExp(`\\[[\\w-]+\\] \\(\\d+\\): (?:.*,\\s*)?${escapeRegExp(player)}(?:,|\\s*$)`);
  const result = await t.env.console("proxy").run(ConsoleCommands.velocityPlayerList, { expect: listed, timeoutMs: 6000 });
  for (const line of result.lines) {
    const match = /\[([\w-]+)\] \(\d+\): (.*)$/.exec(line);
    if (match?.[2]?.split(/,\s*/).includes(player)) return match[1] ?? null;
  }
  return null;
}

export interface HubMember {
  name: string;
  keyName: string | null;
  hubConnected: boolean;
}

export async function hubMembers(t: ScenarioContext): Promise<HubMember[]> {
  const result = await t.instance.apiWithCredentials(Endpoints.connectedServers);
  t.require(result.status === HttpStatus.ok, `the connected servers list answered ${result.status}: ${result.text}`);
  return jsonArray(result.json, "servers")
    .filter((server) => jsonString(server, "role") === "SERVER_ROLE_MEMBER")
    .map((server) => ({
      name: jsonString(server, "name") ?? "",
      keyName: jsonString(server, "keyName"),
      hubConnected: jsonField(server, "hubConnected") === true,
    }));
}

export async function awaitMembersOnHub(t: ScenarioContext, members: readonly string[], timeoutMs = 90_000): Promise<HubMember[]> {
  const deadline = Date.now() + timeoutMs;
  let linked: HubMember[] = [];
  while (Date.now() < deadline) {
    linked = (await hubMembers(t)).filter((member) => member.hubConnected);
    if (members.every((name) => linked.some((member) => member.name === name || member.keyName === name))) return linked;
    await sleep(1000);
  }
  return t.fail(`servers ${members.join(", ")} are not all linked to the network hub (linked: ${linked.map((member) => member.name).join(", ") || "none"})`);
}

export async function awaitProxiedServer(t: ScenarioContext, name: string, state: ProxiedServerState, timeoutMs = 60_000): Promise<ListedProxiedServer> {
  const deadline = Date.now() + timeoutMs;
  let listed: ListedProxiedServer[] = [];
  while (Date.now() < deadline) {
    listed = await listProxiedServers(t.instance);
    const match = listed.find((server) => server.name === name && server.state === state);
    if (match) return match;
    await sleep(1000);
  }
  t.evidence("proxy servers", listed);
  return t.fail(`the panel does not list the proxy server ${name} as ${state}`);
}

export function memberNames(t: ScenarioContext): string[] {
  return t.env.serverNames().filter((name) => t.env.server(name).role === "member");
}

export async function awaitHotbarSlot(t: ScenarioContext, bot: TestBot, pattern: RegExp, timeoutMs = 15_000): Promise<WindowSlot> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const slot = bot.findHotbarSlot(pattern);
    if (slot) return slot;
    await sleep(250);
  }
  t.evidence(`${bot.username} hotbar`, { hotbar: bot.hotbar().map((slot) => slot.customName ?? slot.displayName), openWindow: bot.readWindow()?.title ?? null });
  return t.fail(`${bot.username} has no hotbar item matching ${pattern.toString()} after ${timeoutMs}ms`);
}

export async function awaitVisibility(bot: TestBot, other: string, visible: boolean, timeoutMs = 10_000): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (bot.canSee(other) === visible) return true;
    await sleep(250);
  }
  return bot.canSee(other) === visible;
}

export async function staffListShowsVanished(t: ScenarioContext, player: string): Promise<boolean | null> {
  const result = await t.consoleRun(ConsoleCommands.staffList, { server: t.coreServer, expect: new RegExp(escapeRegExp(player)), timeoutMs: 6000 });
  const entry = result.lines.find((line) => line.includes(player));
  return entry === undefined ? null : StaffMessages.staffListVanishTag.test(entry);
}

export async function awaitStaffListVanished(t: ScenarioContext, player: string, vanished: boolean, timeoutMs = 10_000): Promise<boolean | null> {
  const deadline = Date.now() + timeoutMs;
  let shown = await staffListShowsVanished(t, player);
  while (shown !== vanished && Date.now() < deadline) shown = await staffListShowsVanished(t, player);
  return shown;
}

export interface MovementProbe {
  moved: number | null;
  from: { x: number; y: number; z: number } | null;
  to: { x: number; y: number; z: number } | null;
  switchedServers: boolean;
}

export async function probeMovement(bot: TestBot, walkMs = 2000): Promise<MovementProbe> {
  await sleep(500);
  const switches = bot.serverSwitches;
  const from = bot.status().position;
  await bot.wander(walkMs);
  await sleep(500);
  const to = bot.status().position;
  const moved = from && to ? Math.hypot(to.x - from.x, to.z - from.z) : null;
  return { moved, from, to, switchedServers: bot.serverSwitches !== switches };
}

export function measuredMovement(t: ScenarioContext, probe: MovementProbe, who: string): number {
  t.require(!probe.switchedServers, `${who} switched servers during the walk, so its movement on one server could not be measured`);
  t.require(probe.moved !== null, `${who} had no position before or after the walk, so its movement could not be measured`);
  return probe.moved;
}

const REPLAY_STEP_MARKER = /Capture Replay/i;
const REPLAY_STEP_SKIP = /^\s*Skip\s*$/i;

export async function passOptionalReplayStep(bot: TestBot): Promise<void> {
  if (bot.findSlot(REPLAY_STEP_MARKER) === null) {
    return;
  }
  const skip = bot.findSlot(REPLAY_STEP_SKIP);
  if (skip === null) {
    throw new Error("the replay step has no Skip button");
  }
  await bot.clickAndAwaitWindow(skip.slot);
}

export interface ApiLogin {
  created: boolean;
  answeredMs: number;
  answers: string[];
}

export function freshPublicAddress(): string {
  return `81.${String(randomInt(1, 255))}.${String(randomInt(1, 255))}.${String(randomInt(1, 255))}`;
}

export async function loginThroughApi(t: ScenarioContext, player: string, ip: string): Promise<ApiLogin> {
  const uuid = offlineUuid(player);
  const timed = async (path: string, protobuf: Uint8Array) => {
    const startedAt = performance.now();
    const answer = await t.instance.apiWithCredentials(path, { method: "POST", auth: "api-key", protobuf });
    return { answer, tookMs: Math.round(performance.now() - startedAt) };
  };
  const login = encodeLogin({ uuid, name: player, ip });
  const checked = await timed(Endpoints.minecraftLoginCheck, login);
  const joined = await timed(Endpoints.minecraftJoin, login);
  const answers = [checked, joined].map(({ answer }) => `${String(answer.status)} ${answer.status < HttpStatus.badRequest ? "" : answer.text}`.trim());
  const created = checked.answer.status === HttpStatus.ok && joined.answer.status === HttpStatus.created;
  if (created) {
    const left = await timed(Endpoints.minecraftDisconnect, encodeDisconnect(uuid, decodeJoin(joined.answer.bytes).sessionStartedAt));
    t.check(`${player} leaves again`, left.answer.status === HttpStatus.ok, { status: left.answer.status, body: left.answer.text });
  }
  return { created, answeredMs: Math.max(checked.tookMs, joined.tookMs), answers };
}
