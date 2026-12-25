import { spawn } from "node:child_process";
import { mkdirSync, rmSync } from "node:fs";
import { join } from "node:path";
import { REPORTS_DIR } from "../lib/paths";
import { runWaitingFlows, selectedFlows, writeFlowReport, type Flow } from "./flows";
import { flowPanelCount, flowsPassed, flowsToRepeat, type FlowResult } from "./flow-panels";
import { recordReplayAnimations } from "./replay-gif";
import { dockerResources } from "../lib/docker";
import { jsonString, type HttpResult, type SessionCredentials } from "../lib/http";
import { AUTOMOD_SUBJECT } from "../lib/live-contract";
import { APPLIED_SUSPECT } from "./automod";
import { findInJson } from "./json";
import { createLogger, type Logger } from "../lib/log";
import { errorMessage } from "../lib/util";
import { SHOTS_OWNER_EMAIL, ShotsBackend } from "./backend";
import { capturePanel, captureSetup, type CaptureOptions, type Shot } from "./capture";
import { bootTime, datasetKey, datasetPort, ensureDataset, type Dataset } from "./dataset";
import { REVIEW_CURRENT, REVIEW_FEEDBACK } from "./paths";
import { acceptAllAsBaseline, buildReview, serveReview } from "./review";
import { PANEL_SCREENS, SETUP_SCREEN_IDS, type ScreenContext } from "./screens";
import { EXAMPLE_PLAYER } from "../seed/dataset";

const REVIEW_PORT = 18300;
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

function flagValue(args: readonly string[], name: string): string | null {
  const index = args.indexOf(name);
  if (index < 0) return null;
  const value = args[index + 1];
  if (value === undefined || value.startsWith("--")) throw new Error(`${name} needs a value`);
  return value;
}

function parseRunFlags(args: readonly string[]): RunFlags {
  const known = new Set(["--only", "--rebuild-dataset", "--baseline", "--check", "--keep-up", "--skip-setup"]);
  for (const arg of args) {
    if (arg.startsWith("--") && !known.has(arg)) throw new Error(`unknown option ${arg}`);
  }
  return {
    only: flagValue(args, "--only"),
    rebuildDataset: args.includes("--rebuild-dataset"),
    baseline: args.includes("--baseline"),
    check: args.includes("--check"),
    keepUp: args.includes("--keep-up"),
    skipSetup: args.includes("--skip-setup"),
  };
}

async function panelGet(backend: ShotsBackend, path: string): Promise<HttpResult> {
  return backend.request(async () => backend.instance().api(path));
}

function publicPathOf(ticket: HttpResult): string | null {
  const url = jsonString(ticket.json, "publicUrl") ?? "";
  if (url === "") return null;
  const parsed = new URL(url);
  return `${parsed.pathname}${parsed.search}`;
}

async function screenContext(backend: ShotsBackend): Promise<ScreenContext> {
  const tickets = await panelGet(backend, "/v1/panel/tickets?limit=50");
  const report = findInJson(tickets.json, (candidate) => (jsonString(candidate, "subject") ?? "").includes(EXAMPLE_PLAYER.name));
  const appeal = findInJson(tickets.json, (candidate) => (jsonString(candidate, "type") ?? "").toLowerCase().includes("appeal"));
  const automod = findInJson(tickets.json, (candidate) => jsonString(candidate, "subject") === AUTOMOD_SUBJECT(APPLIED_SUSPECT.name));
  const reportTicketId = jsonString(report, "id");
  const appealId = jsonString(appeal, "id");
  const publicSource = appealId ?? reportTicketId;
  const publicTicketPath = publicSource === null ? null : publicPathOf(await panelGet(backend, `/v1/panel/tickets/${encodeURIComponent(publicSource)}`));
  const reportTicket = reportTicketId === null ? null : await panelGet(backend, `/v1/panel/tickets/${encodeURIComponent(reportTicketId)}`);
  const voiceMedia = reportTicket === null ? null : findInJson(reportTicket.json, (candidate) => jsonString(candidate, "kind") === "MEDIA_KIND_VOICE");
  return { reportTicketId, publicTicketPath, voiceClipId: jsonString(voiceMedia, "id"), automodTicketId: jsonString(automod, "id") };
}

function wantsSetup(flags: RunFlags): boolean {
  if (flags.skipSetup) return false;
  return flags.only === null || SETUP_SCREEN_IDS.some((screen) => screen.includes(flags.only ?? ""));
}

function wantsPanel(flags: RunFlags): boolean {
  return flags.only === null || PANEL_SCREENS.some((screen) => screen.id.includes(flags.only ?? ""));
}

async function afterAllEnded<T>(runs: readonly Promise<T>[]): Promise<T[]> {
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

async function setupShots(backend: ShotsBackend, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  try {
    await backend.start({ kind: "fresh" }, bootTime());
    return await captureSetup(backend, options, logger);
  } finally {
    await backend.stop();
  }
}

async function panelShots(backend: ShotsBackend, dataset: Dataset, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  const credentials = await startSeeded(backend, dataset);
  return capturePanel({ backend, credentials, screens: PANEL_SCREENS, context: await screenContext(backend) }, options, logger);
}

async function bothShots(first: ShotsBackend, dataset: Dataset, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  const [seeded] = await first.besides(["seeded"]);
  if (seeded === undefined) throw new Error("no second screenshot panel was opened");
  const setup = setupShots(first, options, logger);
  const panel = panelShots(seeded, dataset, options, logger).finally(async () => seeded.stop());
  return (await afterAllEnded([setup, panel])).flat();
}

async function capture(backend: ShotsBackend, flags: RunFlags, logger: Logger): Promise<{ shots: Shot[]; datasetRebuilt: boolean }> {
  const options = { outDir: REVIEW_CURRENT, only: flags.only };
  const setup = wantsSetup(flags);
  if (!setup && !wantsPanel(flags)) throw new Error("no screen matches these options");
  if (!wantsPanel(flags)) return { shots: await setupShots(backend, options, logger), datasetRebuilt: false };
  const dataset = await ensureDataset(backend, logger, { rebuild: flags.rebuildDataset });
  if (setup && !flags.keepUp) return { shots: await bothShots(backend, dataset, options, logger), datasetRebuilt: dataset.rebuilt };
  const setupFirst = setup ? await setupShots(backend, options, logger) : [];
  return { shots: [...setupFirst, ...(await panelShots(backend, dataset, options, logger))], datasetRebuilt: dataset.rebuilt };
}

async function run(args: readonly string[], logger: Logger): Promise<number> {
  const flags = parseRunFlags(args);
  const started = Date.now();
  const backend = await ShotsBackend.open(logger, datasetPort());
  const complete = flags.only === null && !flags.skipSetup;
  if (complete) rmSync(REVIEW_CURRENT, { recursive: true, force: true });
  mkdirSync(REVIEW_CURRENT, { recursive: true });
  let result: { shots: Shot[]; datasetRebuilt: boolean };
  try {
    result = await capture(backend, flags, logger);
  } finally {
    if (flags.keepUp) logger.info(`the screenshot panel stays up at ${backend.baseUrl}`);
    else await backend.stop();
  }
  const seconds = Math.round((Date.now() - started) / 1000);
  const failing = result.shots.filter((shot) => shot.problems.length > 0);
  if (flags.check || (flags.baseline && failing.length > 0)) {
    for (const shot of failing) logger.warn(`${shot.screen}.${shot.variant.id}: ${shot.problems.join("; ")}`);
    if (flags.baseline) logger.warn("the baseline stays as it was: every screenshot must be taken without problems first");
    logger.info(`${String(result.shots.length)} screenshots in ${String(seconds)} s, ${String(failing.length)} with problems`);
    return failing.length > 0 ? 1 : 0;
  }
  if (flags.baseline) {
    logger.info(`${String(acceptAllAsBaseline())} screenshots are the new baseline (${String(seconds)} s)`);
    return 0;
  }
  const state = await buildReview(result.shots, { datasetRebuilt: result.datasetRebuilt, complete });
  const counts = { changed: 0, new: 0, removed: 0 };
  for (const entry of state.entries) counts[entry.status] += 1;
  logger.info(`${String(state.captured)} screenshots in ${String(seconds)} s: ${String(state.unchanged)} unchanged, ${String(counts.changed)} changed, ${String(counts.new)} new, ${String(counts.removed)} removed`);
  for (const problem of state.problems) logger.warn(`${problem.id}: ${problem.problems.join("; ")}`);
  if (state.entries.length > 0) logger.info(`review them with: npm run review (feedback lands in ${REVIEW_FEEDBACK})`);
  return state.problems.length > 0 ? 1 : 0;
}

async function flows(args: readonly string[], logger: Logger): Promise<number> {
  const selected = selectedFlows(flagValue(args, "--only"));
  const names = selected.map((flow) => flow.name);
  const outDir = join(REPORTS_DIR, "flows", new Date().toISOString().replace(/[:.]/g, "-"));
  const backend = await ShotsBackend.open(logger, datasetPort());
  const dataset = await ensureDataset(backend, logger, { rebuild: false }).finally(async () => backend.stop());
  const panelProblems: string[] = [];
  const runOn = async (panel: ShotsBackend, queue: Flow[]): Promise<FlowResult[]> => {
    const results: FlowResult[] = [];
    const noteProblem = (error: unknown): void => {
      panelProblems.push(`${panel.name}: ${errorMessage(error)}`);
    };
    try {
      await runWaitingFlows(queue, { backend: panel, owner: await startSeeded(panel, dataset), outDir, logger }, results);
    } catch (error) {
      noteProblem(error);
    }
    await panel.stop().catch(noteProblem);
    return results;
  };
  const waiting = [...selected];
  const count = flowPanelCount(await dockerResources(), selected.length);
  const others = await backend.besides(Array.from({ length: count - 1 }, (_, index) => `flows-${String(index + 2)}`));
  logger.info(`running ${String(selected.length)} flows on ${String(count)} panels`);
  const first = (await Promise.all([backend, ...others].map(async (panel) => runOn(panel, waiting)))).flat();
  first.sort((left, right) => names.indexOf(left.name) - names.indexOf(right.name));
  const alone: FlowResult[] = [];
  const repeated = flowsToRepeat(first);
  const freshPanels = await backend.besides(repeated.map((_, index) => `again-${String(index + 1)}`));
  for (const [index, panel] of freshPanels.entries()) alone.push(...(await runOn(panel, selected.filter((flow) => flow.name === repeated[index]))));
  const result = { first, alone, notRun: waiting.map((flow) => flow.name), panelProblems };
  writeFlowReport(result, outDir);
  for (const problem of panelProblems) logger.error(`a flow panel failed: ${problem}`);
  logger.info(`${String(first.filter((flow) => flow.ok).length)} of ${String(selected.length)} flows passed; report: ${join(outDir, "flows.md")}`);
  return flowsPassed(result) ? 0 : 1;
}

async function serve(logger: Logger): Promise<void> {
  const backend = await ShotsBackend.open(logger, datasetPort());
  try {
    const dataset = await ensureDataset(backend, logger, { rebuild: false });
    backend.useSession({ cookies: dataset.meta.cookies, sessionKey: dataset.meta.sessionKey }, dataset.meta.apiKey);
    await backend.start({ kind: "snapshot", dir: dataset.dir }, bootTime());
    logger.info(`the seeded panel is up at ${backend.baseUrl} (owner ${SHOTS_OWNER_EMAIL}; sign-in codes print in docker logs ${backend.container}); Ctrl-C stops it`);
    await new Promise<void>((resolve) => {
      const keepAlive = setInterval(() => undefined, 60_000);
      const stop = () => {
        clearInterval(keepAlive);
        resolve();
      };
      process.once("SIGINT", stop);
      process.once("SIGTERM", stop);
    });
  } finally {
    await backend.stop();
  }
}

async function review(args: readonly string[], logger: Logger): Promise<void> {
  const port = Number(flagValue(args, "--port") ?? REVIEW_PORT);
  const url = await serveReview(port);
  logger.info(`review page: ${url} (Ctrl-C to stop)`);
  if (!args.includes("--no-open") && process.platform === "darwin") spawn("open", [url], { stdio: "ignore", detached: true }).unref();
}

async function main(): Promise<void> {
  const logger = createLogger("shots");
  const [command = "run", ...args] = process.argv.slice(2);
  try {
    if (command === "run") process.exitCode = await run(args, logger);
    else if (command === "review") await review(args, logger);
    else if (command === "serve") await serve(logger);
    else if (command === "dataset-key") process.stdout.write(`${datasetKey()}\n`);
    else if (command === "flows") process.exitCode = await flows(args, logger);
    else if (command === "replay-gif") logger.info(`replay animations: ${(await recordReplayAnimations(logger)).join(", ")}`);
    else throw new Error(`unknown command ${command}; use run, review, flows, serve, dataset-key, or replay-gif`);
  } catch (error) {
    logger.error(errorMessage(error));
    process.exitCode = 1;
  }
}

await main();
