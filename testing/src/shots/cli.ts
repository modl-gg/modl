import { spawn } from "node:child_process";
import { join } from "node:path";
import { AiStub } from "../lib/ai/ai-stub";
import { REPORTS_DIR } from "../lib/paths";
import type { FlowPanel } from "./flows/flow-context";
import { runWaitingFlows, selectedFlows, writeFlowReport, type Flow } from "./flows/flows";
import { flowPanelCount, flowsPassed, flowsToRepeat, type FlowResult } from "./flows/flow-panels";
import { recordReplayTakes } from "./replay-gif/record";
import { cancellable, currentSignal, throwIfCancelled, uncancelled } from "../lib/cancellation";
import { flagPositiveInteger, flagSet, flagText, parseArgs, type FlagTable, type ParsedArgs } from "../lib/cli-args";
import { dockerResources } from "../lib/docker/docker";
import { Endpoints } from "../lib/contract/contract";
import { jsonString, type HttpResult, type SessionCredentials } from "../lib/panel/http";
import { interruptOnSignal, SignalInterruption } from "../lib/interruption";
import { AUTOMOD_SUBJECT } from "../lib/ai/live-contract";
import { APPLIED_SUSPECT } from "./automod";
import { findInJson } from "./json";
import { createLogger, type Logger } from "../lib/log";
import { removeOlderThan, REPORT_RETENTION_MS } from "../lib/retention";
import { errorMessage, sleep } from "../lib/util";
import { SHOTS_OWNER_EMAIL, ShotsBackend } from "./backend";
import { capturePanel, captureSetup, type CaptureOptions, type Shot } from "./capture";
import { bootTime, datasetKey, datasetPort, ensureDataset, type Dataset } from "./dataset";
import { REVIEW_FEEDBACK } from "./paths";
import { acceptAsBaseline, buildReview, emptyIncoming, REVIEW_FOLDERS, serveReview } from "./review";
import { PANEL_SCREENS, SETUP_SCREEN_IDS, type ScreenContext } from "./screens";
import { EXAMPLE_PLAYER } from "../seed/dataset";

const REVIEW_PORT = 18300;
const FLOW_REPORTS = join(REPORTS_DIR, "flows");
const SERVE_IDLE_MS = 60_000;
const DEFAULT_REPLAY_TAKES = 3;
const PANEL_WARM_UP = [
  "/v1/public/settings",
  "/v1/panel/auth/me",
  "/v1/panel/auth/permissions",
  "/v1/panel/setup",
  "/v1/panel/roles",
  "/v1/panel/tickets?limit=50",
  `/v1/panel/players/${EXAMPLE_PLAYER.uuid}`,
];

interface RunFlags {
  only: string | null;
  rebuildDataset: boolean;
  baseline: boolean;
  check: boolean;
  keepUp: boolean;
  skipSetup: boolean;
}

function runFlags(flags: ParsedArgs["flags"]): RunFlags {
  return {
    only: flagText(flags, "only") ?? null,
    rebuildDataset: flagSet(flags, "rebuild-dataset"),
    baseline: flagSet(flags, "baseline"),
    check: flagSet(flags, "check"),
    keepUp: flagSet(flags, "keep-up"),
    skipSetup: flagSet(flags, "skip-setup"),
  };
}

async function panelGet(backend: ShotsBackend, path: string): Promise<HttpResult> {
  return backend.request(async () => backend.instance().api(path));
}

async function publicPathOf(backend: ShotsBackend, ticket: HttpResult): Promise<string | null> {
  const [id, playerUuid, playerName] = ["id", "creatorUuid", "creatorName"].map((field) => jsonString(ticket.json, field));
  if (!id || !playerUuid || !playerName) return null;
  const claimed = await backend.request(async () =>
    backend.instance().apiWithCredentials(Endpoints.minecraftTicketClaim(id), { method: "POST", json: { playerUuid, playerName }, auth: "api-key" }));
  const url = jsonString(claimed.json, "publicUrl") ?? "";
  if (url === "") return null;
  const parsed = new URL(url);
  return `${parsed.pathname}${parsed.search}`;
}

async function screenContext(backend: ShotsBackend): Promise<ScreenContext> {
  const tickets = await panelGet(backend, "/v1/panel/tickets?limit=50");
  const report = findInJson(tickets.json, (candidate) => (jsonString(candidate, "subject") ?? "").includes(EXAMPLE_PLAYER.name));
  const appeal = findInJson(tickets.json, (candidate) => (jsonString(candidate, "type") ?? "").toLowerCase().includes("appeal"));
  const automod = findInJson(tickets.json, (candidate) => jsonString(candidate, "subject") === AUTOMOD_SUBJECT(APPLIED_SUSPECT.name));
  const article = findInJson((await panelGet(backend, "/v1/panel/knowledgebase/categories")).json, (candidate) => jsonString(candidate, "categoryId") !== null);
  const reportTicketId = jsonString(report, "id");
  const appealId = jsonString(appeal, "id");
  const publicSource = appealId ?? reportTicketId;
  const publicTicketPath = publicSource === null ? null : await publicPathOf(backend, await panelGet(backend, `/v1/panel/tickets/${encodeURIComponent(publicSource)}`));
  const reportTicket = reportTicketId === null ? null : await panelGet(backend, `/v1/panel/tickets/${encodeURIComponent(reportTicketId)}`);
  const voiceMedia = reportTicket === null ? null : findInJson(reportTicket.json, (candidate) => jsonString(candidate, "kind") === "MEDIA_KIND_VOICE");
  return { reportTicketId, publicTicketPath, voiceClipId: jsonString(voiceMedia, "id"), automodTicketId: jsonString(automod, "id"), articleId: jsonString(article, "id") };
}

function wantsSetup(flags: RunFlags): boolean {
  if (flags.skipSetup) return false;
  return flags.only === null || SETUP_SCREEN_IDS.some((screen) => screen.includes(flags.only ?? ""));
}

function wantsPanel(flags: RunFlags): boolean {
  return flags.only === null || PANEL_SCREENS.some((screen) => screen.id.includes(flags.only ?? ""));
}

async function afterAllEnded<T extends readonly Promise<unknown>[] | []>(runs: T): Promise<{ -readonly [Run in keyof T]: Awaited<T[Run]> }> {
  await Promise.allSettled(runs);
  return Promise.all(runs);
}

async function startSeeded(backend: ShotsBackend, dataset: Dataset): Promise<SessionCredentials> {
  const owner = { cookies: dataset.meta.cookies, sessionKey: dataset.meta.sessionKey };
  backend.useSession(owner, dataset.meta.apiKey);
  await backend.start({ kind: "snapshot", dir: dataset.dir }, bootTime());
  await backend.warmUp(PANEL_WARM_UP);
  return owner;
}

async function stopPanel(backend: ShotsBackend): Promise<void> {
  await uncancelled(async () => backend.stop());
}

async function startFlowPanel(backend: ShotsBackend, dataset: Dataset): Promise<FlowPanel> {
  try {
    return { backend, owner: await startSeeded(backend, dataset), stub: await AiStub.start(backend.project) };
  } catch (error) {
    await stopPanel(backend);
    throw error;
  }
}

async function setupShots(backend: ShotsBackend, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  try {
    await backend.start({ kind: "fresh" }, bootTime());
    return await captureSetup(backend, options, logger);
  } finally {
    await stopPanel(backend);
  }
}

async function panelShots(backend: ShotsBackend, credentials: SessionCredentials, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  return capturePanel({ backend, credentials, screens: PANEL_SCREENS, context: await screenContext(backend) }, options, logger);
}

async function bothShots(fresh: ShotsBackend, dataset: Dataset, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  const [seeded] = await fresh.besides(["seeded"]);
  if (seeded === undefined) throw new Error("no second screenshot panel was opened");
  try {
    const [credentials] = await afterAllEnded([startSeeded(seeded, dataset), fresh.start({ kind: "fresh" }, bootTime())]);
    return (await afterAllEnded([captureSetup(fresh, options, logger), panelShots(seeded, credentials, options, logger)])).flat();
  } finally {
    await afterAllEnded([stopPanel(fresh), stopPanel(seeded)]);
  }
}

async function capture(backend: ShotsBackend, flags: RunFlags, logger: Logger): Promise<{ shots: Shot[]; datasetRebuilt: boolean }> {
  const options = { outDir: REVIEW_FOLDERS.incoming, only: flags.only };
  const setup = wantsSetup(flags);
  if (!setup && !wantsPanel(flags)) throw new Error("no screen matches these options");
  if (!wantsPanel(flags)) return { shots: await setupShots(backend, options, logger), datasetRebuilt: false };
  const dataset = await ensureDataset(backend, logger, { rebuild: flags.rebuildDataset });
  if (setup && !flags.keepUp) return { shots: await bothShots(backend, dataset, options, logger), datasetRebuilt: dataset.rebuilt };
  const setupFirst = setup ? await setupShots(backend, options, logger) : [];
  return { shots: [...setupFirst, ...(await panelShots(backend, await startSeeded(backend, dataset), options, logger))], datasetRebuilt: dataset.rebuilt };
}

async function endRun(backend: ShotsBackend, flags: RunFlags, logger: Logger): Promise<void> {
  const interrupted = currentSignal()?.aborted === true;
  if (flags.keepUp && !interrupted && (await backend.isRunning())) logger.info(`the screenshot panel stays up at ${backend.baseUrl}`);
  else await stopPanel(backend);
}

async function run(args: ParsedArgs["flags"], logger: Logger): Promise<number> {
  const flags = runFlags(args);
  const started = Date.now();
  const backend = await ShotsBackend.open(logger, datasetPort());
  const complete = flags.only === null && !flags.skipSetup;
  emptyIncoming(REVIEW_FOLDERS);
  let result: { shots: Shot[]; datasetRebuilt: boolean };
  try {
    result = await capture(backend, flags, logger);
  } finally {
    await endRun(backend, flags, logger);
  }
  throwIfCancelled();
  const seconds = Math.round((Date.now() - started) / 1000);
  const failing = result.shots.filter((shot) => shot.problems.length > 0);
  if (flags.check || (flags.baseline && failing.length > 0)) {
    for (const shot of failing) logger.warn(`${shot.screen}.${shot.variant.id}: ${shot.problems.join("; ")}`);
    if (flags.baseline) logger.warn("the baseline stays as it was: every screenshot must be taken without problems first");
    logger.info(`${String(result.shots.length)} screenshots in ${String(seconds)} s, ${String(failing.length)} with problems`);
    return failing.length > 0 ? 1 : 0;
  }
  if (flags.baseline) {
    logger.info(`${String(acceptAsBaseline(REVIEW_FOLDERS, result.shots, { complete }))} screenshots are the new baseline (${String(seconds)} s)`);
    return 0;
  }
  const state = await buildReview(REVIEW_FOLDERS, result.shots, { datasetRebuilt: result.datasetRebuilt, complete });
  const counts = { changed: 0, new: 0, removed: 0 };
  for (const entry of state.entries) counts[entry.status] += 1;
  logger.info(`${String(state.captured)} screenshots in ${String(seconds)} s: ${String(state.unchanged)} unchanged, ${String(counts.changed)} changed, ${String(counts.new)} new, ${String(counts.removed)} removed`);
  for (const problem of state.problems) logger.warn(`${problem.id}: ${problem.problems.join("; ")}`);
  if (state.entries.length > 0) logger.info(`review them with: npm run review (feedback lands in ${REVIEW_FEEDBACK})`);
  return state.problems.length > 0 ? 1 : 0;
}

async function flows(args: ParsedArgs["flags"], logger: Logger): Promise<number> {
  const selected = selectedFlows(flagText(args, "only") ?? null);
  const names = selected.map((flow) => flow.name);
  removeOlderThan(FLOW_REPORTS, REPORT_RETENTION_MS);
  const outDir = join(FLOW_REPORTS, new Date().toISOString().replace(/[:.]/g, "-"));
  const backend = await ShotsBackend.open(logger, datasetPort());
  const dataset = await ensureDataset(backend, logger, { rebuild: false }).finally(async () => stopPanel(backend));
  const panelProblems: string[] = [];
  const noteProblem = (panel: ShotsBackend, error: unknown): void => {
    panelProblems.push(`${panel.name}: ${errorMessage(error)}`);
  };
  const runOn = async (backends: readonly ShotsBackend[], queue: Flow[]): Promise<FlowResult[]> => {
    const results: FlowResult[] = [];
    const panels: FlowPanel[] = [];
    await Promise.all(backends.map(async (panel) => startFlowPanel(panel, dataset).then(
      (started) => void panels.push(started),
      (error: unknown) => {
        noteProblem(panel, error);
      },
    )));
    await Promise.all(panels.map(async (panel) => runWaitingFlows(queue, panel, { outDir, logger }, results).catch((error: unknown) => {
      noteProblem(panel.backend, error);
    })));
    await Promise.all(panels.map(async ({ backend: panel }) => stopPanel(panel).catch((error: unknown) => {
      noteProblem(panel, error);
    })));
    return results;
  };
  const waiting = [...selected];
  const count = flowPanelCount(await dockerResources(), selected.length);
  const others = await backend.besides(Array.from({ length: count - 1 }, (_, index) => `flows-${String(index + 2)}`));
  logger.info(`running ${String(selected.length)} flows on ${String(count)} panels`);
  const first = await runOn([backend, ...others], waiting);
  throwIfCancelled();
  first.sort((left, right) => names.indexOf(left.name) - names.indexOf(right.name));
  const alone: FlowResult[] = [];
  const repeated = flowsToRepeat(first);
  const freshPanels = await backend.besides(repeated.map((_, index) => `again-${String(index + 1)}`));
  for (const [index, panel] of freshPanels.entries()) alone.push(...(await runOn([panel], selected.filter((flow) => flow.name === repeated[index]))));
  throwIfCancelled();
  const result = { first, alone, notRun: waiting.map((flow) => flow.name), panelProblems };
  writeFlowReport(result, outDir);
  for (const problem of panelProblems) logger.error(`a flow panel failed: ${problem}`);
  logger.info(`${String(first.filter((flow) => flow.ok).length)} of ${String(selected.length)} flows passed; report: ${join(outDir, "flows.md")}`);
  return flowsPassed(result) ? 0 : 1;
}

async function serve(logger: Logger): Promise<never> {
  const backend = await ShotsBackend.open(logger, datasetPort());
  try {
    const dataset = await ensureDataset(backend, logger, { rebuild: false });
    backend.useSession({ cookies: dataset.meta.cookies, sessionKey: dataset.meta.sessionKey }, dataset.meta.apiKey);
    await backend.start({ kind: "snapshot", dir: dataset.dir }, bootTime());
    logger.info(`the seeded panel is up at ${backend.baseUrl} (owner ${SHOTS_OWNER_EMAIL}; sign-in codes print in docker logs ${backend.container}); Ctrl-C stops it`);
    for (;;) await sleep(SERVE_IDLE_MS);
  } finally {
    await stopPanel(backend);
  }
}

async function review(args: ParsedArgs["flags"], logger: Logger): Promise<number> {
  const url = await serveReview(REVIEW_FOLDERS, flagPositiveInteger(args, "port") ?? REVIEW_PORT);
  logger.info(`review page: ${url} (Ctrl-C to stop)`);
  if (!flagSet(args, "no-open") && process.platform === "darwin") spawn("open", [url], { stdio: "ignore", detached: true }).unref();
  return 0;
}

interface Command {
  flags: FlagTable;
  interruptible: boolean;
  execute: (flags: ParsedArgs["flags"], logger: Logger) => Promise<number>;
}

const COMMANDS: ReadonlyMap<string, Command> = new Map<string, Command>([
  ["run", {
    flags: { only: "value", "rebuild-dataset": "boolean", baseline: "boolean", check: "boolean", "keep-up": "boolean", "skip-setup": "boolean" },
    interruptible: true,
    execute: run,
  }],
  ["review", { flags: { port: "value", "no-open": "boolean" }, interruptible: false, execute: review }],
  ["flows", { flags: { only: "value" }, interruptible: true, execute: flows }],
  ["serve", { flags: {}, interruptible: true, execute: async (_flags, logger) => serve(logger) }],
  ["down", {
    flags: {},
    interruptible: false,
    execute: async (_flags, logger) => {
      await ShotsBackend.removeAll(logger);
      return 0;
    },
  }],
  ["dataset-key", {
    flags: {},
    interruptible: false,
    execute: async () => {
      process.stdout.write(`${datasetKey()}\n`);
      return Promise.resolve(0);
    },
  }],
  ["replay-gif", {
    flags: { takes: "value" },
    interruptible: true,
    execute: async (flags, logger) => {
      const takes = flagPositiveInteger(flags, "takes") ?? DEFAULT_REPLAY_TAKES;
      logger.info(`replay takes: ${(await recordReplayTakes(takes, logger)).join(", ")}`);
      return 0;
    },
  }],
]);

async function interruptible(logger: Logger, body: () => Promise<number>): Promise<number> {
  const interruption = new AbortController();
  const releaseSignals = interruptOnSignal(interruption, logger);
  try {
    return await cancellable(interruption.signal, body);
  } catch (error) {
    const reason: unknown = interruption.signal.reason;
    if (!(reason instanceof SignalInterruption)) throw error;
    if (error !== reason) logger.error(errorMessage(error));
    return reason.exitCode;
  } finally {
    releaseSignals();
  }
}

async function main(): Promise<void> {
  const logger = createLogger("shots");
  const [name = "run", ...args] = process.argv.slice(2);
  try {
    const command = COMMANDS.get(name);
    if (command === undefined) throw new Error(`unknown command ${name}; use ${[...COMMANDS.keys()].join(", ")}`);
    const { positional, flags } = parseArgs(args, command.flags);
    if (positional.length > 0) throw new Error(`${name} takes no argument ${positional.join(" ")}`);
    const execute = async (): Promise<number> => command.execute(flags, logger);
    process.exitCode = command.interruptible ? await interruptible(logger, execute) : await execute();
  } catch (error) {
    logger.error(errorMessage(error));
    process.exitCode = 1;
  }
}

await main();
