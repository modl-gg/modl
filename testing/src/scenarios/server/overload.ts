import { get } from "node:http";
import { ConsoleCommands, ConsolePatterns, Endpoints, PlayerNotices, punishmentIssued } from "../../lib/contract/contract";
import { liveHeapMegabytes, maxHeapMegabytes } from "../../lib/docker/jvm-heap";
import { HttpStatus, jsonArray, jsonField, type HttpResult } from "../../lib/panel/http";
import { patchConnection } from "../../lib/topology/server-files";
import { errorMessage, sleep } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectJoinRefused } from "../join-support";
import { awaitMembersOnHub, memberNames } from "../network-support";
import { ownerSession } from "../session-support";
import { Attack, everyKindAnswered, publicNetworks, type Unanswered } from "./overload-attack";
import { chunkedBodies, emptyAndNestedObjects, everyBody, numberArrays, protobufBodies, repeatedUnit, unfinishedBodies, type Payload } from "./overload-payloads";

const HOLD_MS = 40_000;
const LONGER_THAN_THE_WATCHDOG_WAITS_MS = 90_000;
const BODY_ATTACKERS = 120;
const ONE_NETWORK_ATTACKERS = 60;
const SOCKET_ATTACKERS = 400;
const UNREAD_ANSWERS = 1500;
const READERS = 200;
const MORE_THAN_EVERY_CONNECTION = 10_000;
const PIPELINED_ANSWERS = 100;
const NETWORKS = 307;
const MALFORMED_QUERIES = 200;
const MALFORMED_TOGETHER = 20;
const READ_AT_LEAST = 40;
const READ_FROM_ONE_NETWORK_AT_LEAST = 8;
const READERS_AT_LEAST = 8;
const ANSWERED_AT_LEAST = 100;
const UPGRADED_AT_LEAST = 50;
const PING_BYTES_AT_LEAST = 100 * 1024 * 1024;
const IMAGE_TIMEOUT_MS = 200_000;
const HEALTH_CALLERS = 1000;
const HEALTH_CALLS_AT_LEAST = 1000;
const CONNECTIONS_PER_MEGABYTE = 2;
const FEWEST_CONNECTIONS = 1024;
const MOST_CONNECTIONS = 8192;
const STRANGERS_SHARE = 5 / 8;
const HEALTH_EVERY_MS = 250;
const ABORTED_AFTER_MS = 250;
const CONNECTION_LIFE_MS = 8000;
const HEALTH_TIMEOUT_MS = 5000;
const HEAP_SAMPLE_AFTER_MS = 8000;
const RECOVERED_WITHIN_MS = 15_000;
const HEAP_SLACK_MEGABYTES = 64;
const HEAP_SHARE_UNDER_ATTACK = 4;
const WAVE_TIMEOUT_MS = 240_000;
const RESTART_TIMEOUT_MS = 480_000;
const ANSWER_MEGABYTES = [14, 3.9];
const ACTIONS_PER_CATEGORY = 50;
const LONGEST_MESSAGE = 4000;
const OUT_OF_MEMORY = /OutOfMemoryError|Java heap space/;
const STACK_TRACE = "InvalidParameterException";
const UPGRADE_HEADERS = { Connection: "Upgrade", Upgrade: "websocket", "Sec-WebSocket-Version": "13", "Sec-WebSocket-Key": "dGhlIHNhbXBsZSBub25jZQ==" };
const SWITCHING_PROTOCOLS = 101;
const PING_FRAME = Buffer.concat([Buffer.from([0x89, 0xfd, 0, 0, 0, 0]), Buffer.alloc(125, "a")]);
const PINGS = 20_000;

interface HealthWatch {
  answers: number;
  slowestMs: number;
  failures: string[];
}

interface Siege {
  t: ScenarioContext;
  attack: Attack;
  banned: string;
  container: string;
  heapBefore: number;
  maxHeap: number;
}

interface Landing {
  landed: boolean;
  report: unknown;
}

interface Wave {
  name: string;
  start: (siege: Siege, holdMs: number) => Promise<Landing>;
  holdMs?: number;
  watchesHeap?: false;
  shutsVisitorsOut?: true;
}

async function statusOf(baseUrl: string, path: string, headers: Readonly<Record<string, string>> = {}): Promise<number> {
  const { hostname, port } = new URL(baseUrl);
  return new Promise((resolve, reject) => {
    const request = get({ hostname, port, path, headers, agent: false, timeout: HEALTH_TIMEOUT_MS }, (answer) => {
      answer.resume();
      resolve(answer.statusCode ?? 0);
    });
    request.on("upgrade", (answer, socket) => {
      socket.destroy();
      resolve(answer.statusCode ?? 0);
    });
    request.on("timeout", () => request.destroy(new Error(`no answer within ${String(HEALTH_TIMEOUT_MS)} ms`)));
    request.on("error", reject);
  });
}

async function askHealth(t: ScenarioContext, watch: HealthWatch): Promise<void> {
  const asked = Date.now();
  try {
    const status = await statusOf(t.instance.baseUrl, Endpoints.panelHealth);
    if (status === HttpStatus.ok) watch.answers++;
    else watch.failures.push(`HTTP ${String(status)}`);
  } catch (error) {
    watch.failures.push(errorMessage(error));
  }
  watch.slowestMs = Math.max(watch.slowestMs, Date.now() - asked);
}

async function watchingHealth(t: ScenarioContext, body: () => Promise<void>): Promise<HealthWatch> {
  const watch: HealthWatch = { answers: 0, slowestMs: 0, failures: [] };
  const asked: Promise<void>[] = [];
  const timer = setInterval(() => asked.push(askHealth(t, watch)), HEALTH_EVERY_MS);
  try {
    await body();
  } finally {
    clearInterval(timer);
    await Promise.all(asked);
  }
  return watch;
}

async function joinsAreChecked(t: ScenarioContext, banned: string, when: string): Promise<void> {
  await expectJoinRefused(t, banned, PlayerNotices.banned);
  const visitor = t.playerName("OvOk");
  const bot = await t.bot(visitor);
  t.check(`a clean player joins ${when}`, bot.connected);
  t.quitBot(visitor);
}

async function heapStaysSmall({ t, container, heapBefore, maxHeap }: Siege): Promise<void> {
  await sleep(HEAP_SAMPLE_AFTER_MS);
  const live = await liveHeapMegabytes(container);
  const allowed = heapBefore + Math.round(maxHeap / HEAP_SHARE_UNDER_ATTACK);
  t.check("the live heap stays small during the attack", live <= allowed, { heapBefore, live, allowed });
}

async function serversStayConnected(t: ScenarioContext): Promise<void> {
  const members = memberNames(t);
  if (members.length > 0) t.evidence("connected servers", await awaitMembersOnHub(t, members, HEALTH_TIMEOUT_MS));
}

async function recoversQuickly(t: ScenarioContext): Promise<void> {
  const deadline = Date.now() + RECOVERED_WITHIN_MS;
  let last = "nothing was asked";
  while (Date.now() < deadline) {
    try {
      const settings = await t.instance.api(Endpoints.publicSettings, { auth: "none", timeoutMs: HEALTH_TIMEOUT_MS });
      if (settings.status === HttpStatus.ok) return;
      last = `HTTP ${String(settings.status)}`;
    } catch (error) {
      last = errorMessage(error);
    }
    await sleep(HEALTH_EVERY_MS);
  }
  t.fail(`the public pages did not answer within ${String(RECOVERED_WITHIN_MS)} ms after the attack: ${last}`);
}

export async function withstand(siege: Siege, wave: Wave): Promise<void> {
  const { t, attack, banned } = siege;
  const holdMs = wave.holdMs ?? HOLD_MS;
  await t.step(wave.name, async () => {
    const since = await t.env.log(t.coreServer).mark();
    const outOfMemoryBefore = (await outOfMemoryLines(t)).length;
    try {
      const health = await watchingHealth(t, async () => {
        const begins = attack.nextBegins();
        const attacking = wave.start(siege, holdMs);
        const checks = (async () => {
          const begunAt = await Promise.race([begins, attacking.then(() => t.fail("the attack never began"))]);
          if (wave.watchesHeap !== false) await heapStaysSmall(siege);
          await joinsAreChecked(t, banned, "during the attack");
          await sleep(Math.max(0, begunAt + holdMs / 2 - Date.now()));
          await joinsAreChecked(t, banned, "late in the attack");
          const lastJoinAfterMs = Date.now() - begunAt;
          t.check("the last join was checked before the attack ended", lastJoinAfterMs < holdMs, { lastJoinAfterMs });
          if (wave.shutsVisitorsOut !== true) await serversStayConnected(t);
        })();
        const [attacked, checked] = await Promise.allSettled([attacking, checks]);
        if (attacked.status === "rejected") throw attacked.reason;
        t.evidence("attack", attacked.value.report);
        t.check("enough of the attack reached the panel", attacked.value.landed, attacked.value.report);
        if (checked.status === "rejected") throw checked.reason;
      });
      t.evidence("health", { ...health, failures: health.failures.length });
      const healthy = wave.shutsVisitorsOut === true || (health.answers > 0 && health.failures.length === 0);
      t.check("health keeps answering", healthy, { answers: health.answers, failed: health.failures.length, reasons: [...new Set(health.failures)].slice(0, 10) });
    } finally {
      const outOfMemory = (await outOfMemoryLines(t)).slice(outOfMemoryBefore);
      t.check("nothing runs out of memory", outOfMemory.length === 0, outOfMemory.slice(0, 5));
      const restarts = await t.env.log(t.coreServer).find(ConsolePatterns.panelSilent, since);
      t.check("the panel never went silent for its server", restarts.length === 0, restarts.map((line) => line.text));
    }
    await recoversQuickly(t);
    await serversStayConnected(t);
  }, { timeoutMs: WAVE_TIMEOUT_MS });
}

function holding(payloads: () => Payload[], connections: number, networks: readonly string[], readAtLeast = READ_AT_LEAST): Wave["start"] {
  const prepared = payloads();
  return async ({ attack }, durationMs) => {
    const report = await attack.hold({ payloads: prepared, connections, networks, durationMs });
    return { landed: report.read >= readAtLeast && report.missingKinds.length === 0 && report.missingRoutes.length === 0, report };
  };
}

function answeredWith(status: number, atLeast: number, report: Unanswered): Landing {
  return { landed: everyKindAnswered(report, status, atLeast), report };
}

function upgrade({ t, attack }: Siege): string {
  return attack.head({ method: "GET", path: Endpoints.realtime, headers: { ...UPGRADE_HEADERS, Origin: t.instance.baseUrl } });
}

async function floodWithPings(siege: Siege): Promise<Landing> {
  const requests = [{ label: "upgrade", first: upgrade(siege), then: repeatedUnit(PING_FRAME, PINGS) }];
  const report = await siege.attack.withoutReading({ requests, connections: SOCKET_ATTACKERS, lifeMs: HOLD_MS, durationMs: HOLD_MS });
  const upgraded = answeredWith(SWITCHING_PROTOCOLS, UPGRADED_AT_LEAST, report);
  return { ...upgraded, landed: upgraded.landed && report.followUpBytes >= PING_BYTES_AT_LEAST };
}

async function abortUpgrades(siege: Siege): Promise<Landing> {
  const requests = [{ label: "upgrade", first: upgrade(siege) }];
  const report = await siege.attack.withoutReading({ requests, connections: SOCKET_ATTACKERS, lifeMs: ABORTED_AFTER_MS, durationMs: HOLD_MS });
  return answeredWith(SWITCHING_PROTOCOLS, UPGRADED_AT_LEAST, report);
}

async function readNothing({ t, attack }: Siege): Promise<Landing> {
  const first = attack.head({ method: "GET", path: Endpoints.quickResponses, headers: t.instance.http.sessionHeaders(Endpoints.quickResponses) });
  const report = await attack.withoutReading({ requests: [{ label: "largest answer", first }], connections: READERS, lifeMs: HOLD_MS, durationMs: HOLD_MS });
  return answeredWith(HttpStatus.ok, READERS_AT_LEAST, report);
}

async function unreadBodies({ attack }: Siege): Promise<Landing> {
  const requests = [
    { label: "health", first: attack.head({ method: "GET", path: Endpoints.panelHealth, headers: { "Content-Length": "1000" }, body: "x" }) },
    { label: "options", first: "OPTIONS * HTTP/1.1\r\nHost: modl\r\nContent-Length: 1000\r\n\r\nx" },
  ];
  const report = await attack.withoutReading({ requests, connections: SOCKET_ATTACKERS, lifeMs: HOLD_MS, durationMs: HOLD_MS });
  return answeredWith(HttpStatus.ok, ANSWERED_AT_LEAST, report);
}

async function unreadAnswers({ attack }: Siege): Promise<Landing> {
  const requests = [Endpoints.panelHealth, "/"].map((path) => ({ label: path, first: attack.head({ method: "GET", path }).repeat(PIPELINED_ANSWERS) }));
  const report = await attack.withoutReading({ requests, connections: UNREAD_ANSWERS, lifeMs: CONNECTION_LIFE_MS, durationMs: HOLD_MS });
  return answeredWith(HttpStatus.ok, ANSWERED_AT_LEAST, report);
}

async function askTheDatabase({ attack }: Siege, durationMs: number): Promise<Landing> {
  const requests = [{ label: "health", first: attack.head({ method: "GET", path: Endpoints.health }) }];
  const report = await attack.withoutReading({ requests, connections: HEALTH_CALLERS, lifeMs: ABORTED_AFTER_MS, durationMs });
  return answeredWith(HttpStatus.ok, HEALTH_CALLS_AT_LEAST, report);
}

async function everyConnection({ attack, maxHeap }: Siege): Promise<Landing> {
  const requests = [{ label: "unfinished request line", first: "G" }];
  const report = await attack.withoutReading({ requests, connections: MORE_THAN_EVERY_CONNECTION, lifeMs: CONNECTION_LIFE_MS, durationMs: HOLD_MS });
  return { landed: report.mostOpen >= connectionsForStrangers(maxHeap), report };
}

function connectionsForStrangers(heapMegabytes: number): number {
  const all = Math.min(MOST_CONNECTIONS, Math.max(FEWEST_CONNECTIONS, heapMegabytes * CONNECTIONS_PER_MEGABYTE));
  return Math.floor(all * STRANGERS_SHARE);
}

function freshNetworks(wave: number): string[] {
  return publicNetworks(NETWORKS, wave * NETWORKS);
}

export const DATABASE_HEALTH_FLOOD: Wave = { name: "health checks that ask the database", start: askTheDatabase, holdMs: LONGER_THAN_THE_WATCHDOG_WAITS_MS, watchesHeap: false };

const WAVES: readonly Wave[] = [
  {
    name: "unfinished bodies from one network",
    start: holding(unfinishedBodies, ONE_NETWORK_ATTACKERS, ["81.19.1.7"], READ_FROM_ONE_NETWORK_AT_LEAST),
    holdMs: LONGER_THAN_THE_WATCHDOG_WAITS_MS,
  },
  { name: "unfinished bodies", start: holding(unfinishedBodies, BODY_ATTACKERS, freshNetworks(0)), holdMs: LONGER_THAN_THE_WATCHDOG_WAITS_MS },
  { name: "unfinished chunked bodies", start: holding(chunkedBodies, BODY_ATTACKERS, freshNetworks(1)), holdMs: LONGER_THAN_THE_WATCHDOG_WAITS_MS },
  { name: "number arrays", start: holding(numberArrays, BODY_ATTACKERS, freshNetworks(2)) },
  { name: "empty objects and nested arrays", start: holding(emptyAndNestedObjects, BODY_ATTACKERS, freshNetworks(3)) },
  { name: "protobuf with empty values and unknown groups", start: holding(protobufBodies, BODY_ATTACKERS, freshNetworks(4)) },
  { name: "paused readers of the largest answer", start: readNothing },
  { name: "bodies nobody reads", start: unreadBodies, watchesHeap: false },
  { name: "websocket ping floods", start: floodWithPings, watchesHeap: false },
  { name: "aborted websocket upgrades", start: abortUpgrades, watchesHeap: false },
  { name: "answers nobody reads", start: unreadAnswers, watchesHeap: false },
  DATABASE_HEALTH_FLOOD,
  { name: "more connections than the panel takes", start: everyConnection, watchesHeap: false, shutsVisitorsOut: true },
  { name: "everything at once from many networks", start: holding(everyBody, SOCKET_ATTACKERS, freshNetworks(5)), holdMs: LONGER_THAN_THE_WATCHDOG_WAITS_MS },
];

async function runWaves(siege: Siege): Promise<void> {
  const { t } = siege;
  const failures: unknown[] = [];
  for (const wave of WAVES) {
    try {
      await withstand(siege, wave);
    } catch (failure) {
      failures.push(failure);
      await t.step(`the server is started again after "${wave.name}"`, async () => {
        t.evidence("killed", await t.kill(t.coreServer));
        t.evidence("started", await t.start(t.coreServer));
        await ownerSession(t);
      }, { timeoutMs: RESTART_TIMEOUT_MS, allowConsoleErrors: true });
    }
  }
  if (failures.length > 0) throw failures[0];
}

function versionOf(settings: HttpResult): unknown {
  return jsonField(jsonField(settings.json, "_meta"), "version") ?? 0;
}

async function saveQuickResponses(t: ScenarioContext, categories: unknown[]): Promise<HttpResult> {
  const current = await t.instance.api(Endpoints.quickResponses);
  return t.instance.api(Endpoints.quickResponses, { method: "PATCH", json: { expectedVersion: versionOf(current), categories } });
}

function quickResponsesOf(megabytes: number): unknown[] {
  const actions = Math.floor((megabytes * 1_000_000) / (LONGEST_MESSAGE + 100));
  return Array.from({ length: Math.ceil(actions / ACTIONS_PER_CATEGORY) }, (_, category) => ({
    id: `overload-${String(category)}`,
    name: `Overload ${String(category)}`,
    ticketTypes: ["support"],
    actions: Array.from({ length: ACTIONS_PER_CATEGORY }, (_ignored, action) => ({
      id: `overload-${String(category)}-${String(action)}`,
      name: `Answer ${String(action)}`,
      message: "a".repeat(LONGEST_MESSAGE),
    })),
  }));
}

async function saveLargestAnswer(t: ScenarioContext): Promise<void> {
  const refusals: string[] = [];
  for (const megabytes of ANSWER_MEGABYTES) {
    const saved = await saveQuickResponses(t, quickResponsesOf(megabytes));
    if (saved.status === HttpStatus.ok) {
      t.evidence("the largest answer in MB", megabytes);
      return;
    }
    refusals.push(`${String(megabytes)} MB: HTTP ${String(saved.status)} ${saved.text.slice(0, 200)}`);
  }
  t.fail(`no large answer could be saved: ${refusals.join("; ")}`);
}

async function malformedQueries(t: ScenarioContext): Promise<void> {
  const loggedBefore = (await t.env.panelLog())?.length ?? 0;
  const statuses: number[] = [];
  while (statuses.length < MALFORMED_QUERIES) {
    statuses.push(...await Promise.all(Array.from({ length: MALFORMED_TOGETHER }, async () => statusOf(t.instance.baseUrl, "/?download=%zz&%=%"))));
  }
  t.evidence("statuses", [...new Set(statuses)]);
  t.check("no malformed query is a server error", statuses.every((status) => status > 0 && (status < 500 || status === 503)), statuses);
  const logged = ((await t.env.panelLog()) ?? "").slice(loggedBefore);
  t.check("the panel log has no stack trace for them", !logged.includes(STACK_TRACE), logged.slice(-2000));
}

async function outOfMemoryLines(t: ScenarioContext): Promise<string[]> {
  const consoles = await Promise.all(t.env.serverNames().map(async (server) => (await t.env.log(server).lines()).map((line) => `${server}: ${line.text}`)));
  const panel = ((await t.env.panelLog()) ?? "").split("\n").map((line) => `panel log: ${line}`);
  return [...consoles.flat(), ...panel].filter((line) => OUT_OF_MEMORY.test(line));
}

async function trustForwardedAddresses(t: ScenarioContext, trusted: boolean): Promise<void> {
  patchConnection(t.env.server(t.coreServer).dataDir, { "embedded.trust-proxy-headers": trusted });
  t.evidence("restart", await t.restart(t.coreServer));
}

export const overload = defineScenario({
  name: "overload",
  description: "memory bombs, unfinished and unread bodies, paused readers, websocket floods, and idle connections, from one network and from hundreds, never stop health, login checks, or connected servers, and the panel works again within seconds",
  topologies: ["standalone", "network"],
  coverage: COVERAGE.referenceLine,
  exclusive: "alone",
  restartsCoreFirst: true,
  async run(t: ScenarioContext) {
    const { container } = t.env.server(t.coreServer);
    const attack = new Attack(t);
    const banned = t.playerName("OvBan");
    try {
      await t.step("the image of the attacker is present", async () => Attack.prepare(), { timeoutMs: IMAGE_TIMEOUT_MS });
      await t.step("the panel trusts forwarded addresses, so the attack can come from many networks", async () => trustForwardedAddresses(t, true), { timeoutMs: RESTART_TIMEOUT_MS });
      const original = await t.step("a banned player and the largest panel answer are prepared", async () => {
        await ownerSession(t);
        const kicked = (await t.bot(banned)).awaitDisconnect(30_000);
        await t.consoleExpect(ConsoleCommands.ban(banned, "harness overload ban"), punishmentIssued("ban", banned));
        t.expectMatch("the player is banned", await kicked, PlayerNotices.banned);
        const current = await t.instance.api(Endpoints.quickResponses);
        t.require(current.status === HttpStatus.ok, `the quick responses were not read: HTTP ${String(current.status)}`);
        await saveLargestAnswer(t);
        return jsonArray(jsonField(current.json, "data"), "categories");
      });
      try {
        const heap = await t.step("the live heap before the attack", async () => {
          const measured = { heapBefore: await liveHeapMegabytes(container), maxHeap: await maxHeapMegabytes(container) };
          t.evidence("heap", measured);
          return measured;
        }, { timeoutMs: WAVE_TIMEOUT_MS });
        await runWaves({ t, attack, banned, container, ...heap });
        await t.step("malformed queries are refused quietly", async () => malformedQueries(t));
        await t.step("the panel and a fresh websocket work after the attack", async () => {
          const profile = await t.instance.api(Endpoints.profile);
          t.check("the owner is still signed in", profile.status === HttpStatus.ok, profile.text.slice(0, 300));
          const opened = await statusOf(t.instance.baseUrl, Endpoints.realtime, { ...UPGRADE_HEADERS, Origin: t.instance.baseUrl });
          t.check("a fresh websocket opens", opened === SWITCHING_PROTOCOLS, opened);
        });
        await t.step("the live heap is back near its start", async () => {
          const heapAfter = await liveHeapMegabytes(container);
          t.check(`the live heap grew by at most ${String(HEAP_SLACK_MEGABYTES)} MB`, heapAfter - heap.heapBefore <= HEAP_SLACK_MEGABYTES, { ...heap, heapAfter });
        }, { timeoutMs: WAVE_TIMEOUT_MS });
      } finally {
        await t.step("the quick responses are as they were", async () => {
          const restored = await saveQuickResponses(t, original);
          t.check("they were saved", restored.status === HttpStatus.ok, restored.text.slice(0, 300));
        });
      }
    } finally {
      await t.step("the panel ignores forwarded addresses again", async () => trustForwardedAddresses(t, false), { timeoutMs: RESTART_TIMEOUT_MS });
    }
  },
});
