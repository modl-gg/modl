import { randomInt } from "node:crypto";
import { JoinRefusedError, type TestBot } from "../lib/bot/bot";
import { cancellable } from "../lib/cancellation";
import { Endpoints, ViaVersionProblems } from "../lib/contract/contract";
import { HttpStatus } from "../lib/panel/http";
import type { LogLine } from "../lib/console/log-lines";
import type { LogMark } from "../lib/console/logs";
import { decodeJoin, encodeDisconnect, encodeLogin } from "../lib/panel/minecraft-api";
import { settings } from "../lib/settings";
import { errorMessage, escapeRegExp, offlineUuid, sleep } from "../lib/util";
import type { ScenarioContext } from "./framework/framework";
import { memberNames } from "./network-support";
import { isLinkedTo, linkOwnerAccount, ownerSession } from "./session-support";

const LEFT_TIMEOUT_MS = 15_000;
const DISCONNECT_HANDLERS_MS = 500;
const SAME_DROP_NANOS = 1_000_000_000n;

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

export async function quitAndAwaitLeft(t: ScenarioContext, ...players: readonly string[]): Promise<void> {
  const watched = async (server: string) => {
    const log = t.env.log(server);
    const since = await log.mark();
    return async (player: string) => log.waitFor(leftServer(player), { since, timeoutMs: LEFT_TIMEOUT_MS });
  };
  const entry = await watched(t.env.state.entryServer);
  const members = await Promise.all(memberNames(t).map(watched));
  for (const player of players) t.quitBot(player);
  await Promise.all(players.map(async (player) =>
    awaitOnEntryAndOneMember(async () => entry(player), members.map((member) => async () => member(player)))));
  await sleep(DISCONNECT_HANDLERS_MS);
}

export function viaDropOf(player: string, since: readonly LogLine[]): string | null {
  const drops = since.filter((line) => ViaVersionProblems.anyDropAfterReload.test(line.text));
  const own = drops.find((line) => ViaVersionProblems.droppedAfterReload(player).test(line.text));
  if (own !== undefined) return own.text;
  const closed = since.find((line) => ViaVersionProblems.closedWithoutReason(player).test(line.text));
  if (closed === undefined) return null;
  const beside = drops.find((line) => line.key >= closed.key - SAME_DROP_NANOS && line.key <= closed.key + SAME_DROP_NANOS);
  return beside === undefined ? null : `${closed.text} (beside ${beside.text})`;
}

export async function viaDropAfterReload(t: ScenarioContext, server: string, bot: TestBot, reloadedAt: LogMark): Promise<string | null> {
  const { kickReason } = bot.status();
  if (kickReason !== null && ViaVersionProblems.kickedAfterReload.test(kickReason)) return kickReason;
  return viaDropOf(bot.username, await t.env.log(server).lines(reloadedAt));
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

export type JoinRefusalContext = Pick<ScenarioContext, "bot" | "quitBot" | "evidence" | "expectMatch" | "fail">;

export async function expectJoinRefused(t: JoinRefusalContext, username: string, expected: RegExp): Promise<string> {
  try {
    await t.bot(username);
  } catch (error) {
    if (!(error instanceof JoinRefusedError)) throw error;
    if (error.kind === "unreachable") return t.fail(`${username} was not refused by the server, the connection failed: ${error.reason}`);
    t.evidence("join refused", error.reason);
    t.expectMatch(`the refusal tells ${username} the reason`, error.reason, expected);
    return error.reason;
  }
  t.quitBot(username);
  return t.fail(`${username} was allowed to join, expected a refusal matching ${expected.toString()}`);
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
