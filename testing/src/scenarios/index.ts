import { join } from "node:path";
import { isDeepStrictEqual } from "node:util";
import { cancellable, cancellationError } from "../lib/cancellation";
import { Environment, type StopReport } from "../lib/environment/environment";
import { down, up, type UpReport } from "../lib/environment/lifecycle";
import type { Logger } from "../lib/log";
import { lineSummary, lineTopologies, LINES, type LineSummary } from "../lib/server/lines";
import { REPORTS_DIR } from "../lib/paths";
import { REPORT_RETENTION_MS, removeOlderThan } from "../lib/retention";
import { LINE_NAMES, readState, type LineName, type TopologyName, type UpOptions } from "../lib/environment/state";
import { resolvedUpOptions, upOptions, type UpRequest } from "../lib/environment/up-request";
import { errorMessage, truncate } from "../lib/util";
import { aiChatReport } from "./ai/ai-chat-report";
import { aiVoiceReport, aiVoiceReportApi, aiVoiceReportOnOpen, transcriptionReal } from "./ai/ai-voice-report";
import { liveChatEscalation, liveChatRules, liveLoad, liveRaid } from "./ai/live-moderation";
import { liveVoice } from "./ai/live-voice";
import { alts } from "./punishment/alts";
import { passwordLogin, passwordRestart, passwordStaff, secondFactorRequired, setupPasswordClaim, totpLogin } from "./panel/auth";
import { banKick } from "./punishment/ban-kick";
import { cloudflareTunnel } from "./panel/cloudflare-tunnel";
import { commandErrors } from "./server/command-errors";
import { commandSources } from "./server/command-sources";
import { consoleAllowlist } from "./server/console-allowlist";
import { databaseMove } from "./panel/database-move";
import { embeddedDownload, embeddedDropIn, embeddedTamperedArchive } from "./update/embedded-archive";
import { fabricUnsupportedMinecraft, fabricWithoutFabricApi, fabricWithoutPacketEvents } from "./mods/fabric";
import { neoforgeUnsupportedMinecraft } from "./mods/forge-family";
import { menusUnavailable, modReplaysUnavailable } from "./mods/mod-servers";
import { notApplicableReason, runScenario, type Scenario, type ScenarioReport } from "./framework/framework";
import { freezeSurvivesDeath } from "./staff/freeze-survives-death";
import { freezeSurvivesRejoin } from "./staff/freeze-survives-rejoin";
import { gui } from "./staff/gui";
import { hostedImport } from "./imports/hosted-import";
import { KnownBreakages, type Judgement } from "./framework/known-breakages";
import { litebansImport } from "./imports/litebans-import";
import {
  advancedbanImport,
  advancedbanMariaDbImport,
  banmanagerImport,
  banmanagerStoppedImport,
  bansystemImport,
  bansystemStoppedImport,
  libertybansImport,
  libertybansStoppedImport,
  vanillaImport,
  vanillaImportOnMods,
} from "./imports/plugin-import";
import { muteChat } from "./punishment/mute-chat";
import { voiceMute, voiceMuteExpiry, voiceMuteNative, voiceMuteReload } from "./voice/voice-mute";
import { voiceMuteRuleChange } from "./voice/voice-mute-rule-change";
import { voiceEvidence, voiceEvidenceBudget, voiceEvidenceNetwork, voiceNotice, voiceStaffCapture } from "./voice/voice-evidence";
import { embeddedNeedsJava21, invalidDateSettings, missingPacketEvents, panelPortInUse, wrongMemberApiKey, wrongRemoteApiKey } from "./server/negative";
import { memberKeyScope } from "./server/member-key-scope";
import { memberReloadResyncsFreeze } from "./staff/member-reload-resyncs-freeze";
import { networkMembers } from "./server/network-members";
import { noBridgePort } from "./server/no-bridge-port";
import { offlinePunishment } from "./punishment/offline-punishment";
import { offlineWarning } from "./punishment/offline-warning";
import { panelLinkLogin } from "./panel/panel-link-login";
import { crashRecovery, restartPersistence } from "./server/persistence";
import { healthFlood } from "./server/health-flood";
import { overload } from "./server/overload";
import { panelSelfRestart } from "./server/panel-self-restart";
import { panelStuckRestart } from "./server/panel-stuck-restart";
import { proxyRestartReleasesFreeze } from "./staff/proxy-restart-releases-freeze";
import { reloadTwice } from "./server/reload-twice";
import { remoteBackendOutage } from "./server/remote-backend-outage";
import { remoteLateBackend } from "./server/remote-late-backend";
import { replay } from "./replay/replay";
import { replayLoad, voiceLoad } from "./replay/replay-load";
import { report } from "./staff/report";
import { setupConfigClaim, setupNoConsole, setupWizard } from "./panel/setup";
import { runAttempts } from "./framework/suite-attempts";
import { suiteVerdict, type KnownBreakageNote, type SuiteObservations, type SuiteResult, type SuiteSummary, type Teardown } from "./framework/suite-summary";
import { smoke } from "./server/smoke";
import { updateCheck, updateDocker } from "./update/update-check";
import { updateEmbedded, updateEmbeddedRollback } from "./update/update-embedded";
import { updateServersCancel, updateServersFailedStart, updateServersHold, updateServersLine, updateServersPatch, updateServersRollback, updateServersRollbackJar } from "./update/update-servers";
import { updateBackupFailure, updateJar, updateJarInterrupted, updateJarRollback, updateManualGuard } from "./update/update-jar";
import { targetSelector } from "./staff/target-selector";
import { vanishQuit } from "./staff/vanish-quit";
import { memberVersionMismatch, versionMismatch } from "./update/version-mismatch";
import { whitelist } from "./server/whitelist";

export const SCENARIOS: readonly Scenario[] = [
  setupWizard,
  setupNoConsole,
  setupConfigClaim,
  setupPasswordClaim,
  hostedImport,
  smoke,
  panelLinkLogin,
  passwordStaff,
  passwordRestart,
  banKick,
  whitelist,
  muteChat,
  totpLogin,
  secondFactorRequired,
  voiceMuteRuleChange,
  voiceMute,
  voiceMuteExpiry,
  voiceMuteNative,
  voiceMuteReload,
  voiceNotice,
  voiceEvidence,
  voiceEvidenceNetwork,
  voiceEvidenceBudget,
  voiceStaffCapture,
  gui,
  report,
  commandErrors,
  commandSources,
  aiChatReport,
  aiVoiceReport,
  aiVoiceReportApi,
  aiVoiceReportOnOpen,
  transcriptionReal,
  liveChatRules,
  liveChatEscalation,
  liveRaid,
  liveVoice,
  liveLoad,
  alts,
  passwordLogin,
  replay,
  replayLoad,
  voiceLoad,
  modReplaysUnavailable,
  menusUnavailable,
  fabricUnsupportedMinecraft,
  neoforgeUnsupportedMinecraft,
  fabricWithoutFabricApi,
  networkMembers,
  memberReloadResyncsFreeze,
  freezeSurvivesRejoin,
  freezeSurvivesDeath,
  proxyRestartReleasesFreeze,
  vanishQuit,
  targetSelector,
  offlineWarning,
  offlinePunishment,
  memberKeyScope,
  noBridgePort,
  remoteLateBackend,
  remoteBackendOutage,
  litebansImport,
  advancedbanImport,
  libertybansImport,
  banmanagerImport,
  bansystemImport,
  vanillaImport,
  vanillaImportOnMods,
  libertybansStoppedImport,
  banmanagerStoppedImport,
  bansystemStoppedImport,
  advancedbanMariaDbImport,
  updateCheck,
  updateJar,
  updateJarRollback,
  updateJarInterrupted,
  updateBackupFailure,
  updateManualGuard,
  updateEmbedded,
  updateEmbeddedRollback,
  updateServersPatch,
  updateServersLine,
  updateServersHold,
  updateServersCancel,
  updateServersRollback,
  updateServersRollbackJar,
  updateServersFailedStart,
  versionMismatch,
  memberVersionMismatch,
  updateDocker,
  consoleAllowlist,
  reloadTwice,
  restartPersistence,
  crashRecovery,
  panelSelfRestart,
  overload,
  healthFlood,
  databaseMove,
  panelStuckRestart,
  embeddedDropIn,
  embeddedTamperedArchive,
  embeddedDownload,
  cloudflareTunnel,
  missingPacketEvents,
  fabricWithoutPacketEvents,
  panelPortInUse,
  wrongMemberApiKey,
  wrongRemoteApiKey,
  invalidDateSettings,
  embeddedNeedsJava21,
];

const KNOWN_LINES: readonly string[] = LINE_NAMES;
const UNKNOWN_SCENARIO_LINES = SCENARIOS.flatMap((scenario) =>
  (scenario.lines ?? []).filter((line) => !KNOWN_LINES.includes(line)).map((line) => `${scenario.name} names the line ${line}`));
if (UNKNOWN_SCENARIO_LINES.length > 0) {
  throw new Error(`scenarios name lines that do not exist (${LINE_NAMES.join(", ")}): ${UNKNOWN_SCENARIO_LINES.join("; ")}`);
}

export const SUITE_ALL = "all";

const BOOT_PROBLEM_CHARS = 1000;

export function scenarioByName(name: string): Scenario {
  const scenario = SCENARIOS.find((candidate) => candidate.name === name);
  if (!scenario) throw new Error(`unknown scenario '${name}' (scenarios: ${SCENARIOS.map((entry) => entry.name).join(", ")}, or ${SUITE_ALL})`);
  return scenario;
}

export function resolveScenarios(names: readonly string[], options: UpOptions): Scenario[] {
  if (names.includes(SUITE_ALL)) return SCENARIOS.filter((scenario) => notApplicableReason(scenario, options) === null);
  return names.map(scenarioByName);
}

export async function suiteAutoUp(topology: string | undefined, request: Omit<UpRequest, "topology">, logger: Logger): Promise<UpOptions | null> {
  if (topology !== undefined) return resolvedUpOptions({ ...request, topology }, logger);
  const chosen = Object.entries(request).filter(([, value]) => value !== undefined).map(([field]) => field);
  if (chosen.length > 0) throw new Error(`the up fields ${chosen.join(", ")} need a topology to boot (--up <topology>, or up in mc_scenario)`);
  return null;
}

export interface SuiteOptions {
  autoUp: UpOptions | null;
  downAfter: boolean;
  claim?: boolean;
  retryFailed?: boolean;
  signal?: AbortSignal;
}

export function sameEnvironment(current: UpOptions, wanted: UpOptions): boolean {
  return isDeepStrictEqual({ ...current, fresh: false }, { ...wanted, fresh: false });
}

async function bootWanted(wanted: UpOptions | null, logger: Logger): Promise<UpReport | null> {
  if (wanted === null) return null;
  const current = readState();
  if (current && current.topology !== wanted.topology) await down({ keepData: false }, logger);
  const reusable = current !== null && !wanted.fresh && sameEnvironment(current.options, wanted);
  return reusable ? null : up(wanted, logger);
}

interface PreparedEnvironment {
  environment: Environment;
  bootProblems: SuiteObservations["bootProblems"];
}

async function prepareEnvironment(wanted: UpOptions | null, logger: Logger): Promise<PreparedEnvironment> {
  const booted = await bootWanted(wanted, logger);
  const bootProblems = (booted?.problems ?? []).map(({ server, message }) => ({ server, message: truncate(message, BOOT_PROBLEM_CHARS) }));
  for (const { server, message } of bootProblems) logger.warn(`${server} printed a console problem during its first boot: ${message}`);
  const environment = Environment.current(logger);
  if (booted === null) await environment.acceptStoppedServers();
  return { environment, bootProblems };
}

async function memoryInUse(logger: Logger): Promise<SuiteObservations["memory"]> {
  const state = readState();
  if (state === null) return [];
  try {
    return await new Environment(state, logger).usedMemory();
  } catch (error) {
    logger.warn(`the memory use of the servers could not be read: ${errorMessage(error)}`);
    return [];
  }
}

function uncleanStopsOf(stopped: readonly StopReport[], logger: Logger): SuiteObservations["uncleanStops"] {
  const unclean = stopped.filter((stop) => !stop.graceful).map(({ server, exitCode }) => ({ server, exitCode }));
  for (const { server, exitCode } of unclean) logger.warn(`${server} did not stop cleanly at the teardown (exit code ${String(exitCode)})`);
  return unclean;
}

function secondsOf(outcome: ScenarioReport): number | undefined {
  if (outcome.finishedAt === undefined) return undefined;
  return (Date.parse(outcome.finishedAt) - Date.parse(outcome.startedAt)) / 1000;
}

interface SuiteTarget {
  topology: TopologyName;
  line: LineName;
}

function knownBreakageOf(judgement: Judgement): KnownBreakageNote | undefined {
  switch (judgement.kind) {
    case "as-run":
      return undefined;
    case "known-race":
    case "known-broken":
    case "breakage-gone":
      return { id: judgement.breakage.id, upstream: judgement.breakage.upstream };
  }
}

export function resultOf(outcome: ScenarioReport, judgement: Judgement): SuiteResult {
  return {
    scenario: outcome.scenario,
    status: judgement.status,
    seconds: secondsOf(outcome),
    reason: judgement.reason,
    report: outcome.file,
    knownBreakage: knownBreakageOf(judgement),
    ...(judgement.kind === "known-race" ? { knownOccurrenceCount: judgement.occurrences } : {}),
  };
}

async function runAttempt(scenario: Scenario, environment: Environment, breakages: KnownBreakages, logger: Logger): Promise<SuiteResult> {
  const { topology } = environment.state;
  const { line } = environment.state.options;
  const run = breakages.forRun(environment.state.options);
  const { report: outcome } = await runScenario(scenario, environment, logger, (record) => run.joinRace(scenario.name, topology, line, record));
  const judgement = run.judge(outcome);
  switch (judgement.kind) {
    case "as-run":
      break;
    case "known-race":
      logger.warn(`${scenario.name} passed, but ${judgement.reason} (${judgement.breakage.upstream}); counted as flaky`);
      break;
    case "known-broken":
      logger.warn(`${scenario.name} failed with known breakage ${judgement.breakage.id} (${judgement.breakage.upstream}); counted apart`);
      break;
    case "breakage-gone":
      logger.warn(`${scenario.name} passed: ${judgement.reason}`);
      break;
  }
  return resultOf(outcome, judgement);
}

function startOptions(options: SuiteOptions): UpOptions | null {
  return options.claim === true && options.autoUp !== null ? { ...options.autoUp, deferSetup: true } : options.autoUp;
}

async function runScenarios(names: readonly string[], options: SuiteOptions, logger: Logger, results: SuiteResult[], observed: SuiteObservations): Promise<SuiteTarget> {
  const breakages = KnownBreakages.load(SCENARIOS.map((scenario) => scenario.name));
  const { environment, bootProblems } = await prepareEnvironment(startOptions(options), logger);
  observed.bootProblems = bootProblems;
  removeOlderThan(join(REPORTS_DIR, "scenarios", environment.state.topology), REPORT_RETENTION_MS);
  const suite = {
    scenarios: resolveScenarios(names, environment.state.options),
    claim: options.claim === true,
    retryFailed: options.retryFailed === true,
    leftRunning: !options.downAfter,
  };
  await runAttempts(suite, async (scenario) => runAttempt(scenario, environment, breakages, logger), environment, logger, results);
  return { topology: environment.state.topology, line: environment.state.options.line };
}

export async function runSuite(names: readonly string[], options: SuiteOptions, logger: Logger): Promise<SuiteSummary> {
  const results: SuiteResult[] = [];
  const observed: SuiteObservations = { bootProblems: [], uncleanStops: [], memory: [] };
  const run = async () => runScenarios(names, options, logger, results, observed);
  let target: SuiteTarget | null = options.autoUp ?? readState()?.options ?? null;
  let interrupted: string | null = null;
  let teardown: Teardown | null = null;
  try {
    target = await (options.signal ? cancellable(options.signal, run) : run());
  } catch (error) {
    if (!options.signal?.aborted) throw error;
    interrupted = cancellationError(options.signal).message;
  } finally {
    if (options.downAfter) {
      if (interrupted === null) observed.memory = await memoryInUse(logger);
      const removal = await down({ keepData: false }, logger);
      observed.uncleanStops = uncleanStopsOf(removal.stopped, logger);
      teardown = removal.clean ? { clean: true } : { clean: false, leftovers: JSON.stringify(removal.leftovers) };
    }
  }
  return { topology: target?.topology ?? null, line: target?.line ?? null, ...suiteVerdict(results, interrupted, teardown), ...observed };
}

export interface ScenarioMatrixEntry extends LineSummary {
  scenarios: Partial<Record<TopologyName, string[]>>;
  notApplicable: Partial<Record<TopologyName, Record<string, string>>>;
}

function notApplicableOn(options: UpOptions): Record<string, string> {
  const reasons: Record<string, string> = {};
  for (const scenario of SCENARIOS) {
    if (!scenario.topologies.includes(options.topology)) continue;
    const reason = notApplicableReason(scenario, options);
    if (reason !== null) reasons[scenario.name] = reason;
  }
  return reasons;
}

export function scenarioMatrix(): ScenarioMatrixEntry[] {
  return LINES.map((line) => ({
    ...lineSummary(line),
    scenarios: Object.fromEntries(
      lineTopologies(line).map((topology) => [
        topology,
        resolveScenarios([SUITE_ALL], upOptions({ topology, line: line.name })).map((scenario) => scenario.name),
      ]),
    ),
    notApplicable: Object.fromEntries(
      lineTopologies(line).map((topology) => [topology, notApplicableOn(upOptions({ topology, line: line.name }))]),
    ),
  }));
}

export function scenarioCatalog(): { name: string; topologies: readonly TopologyName[]; lines: readonly LineName[]; description: string }[] {
  return SCENARIOS.map((scenario) => ({
    name: scenario.name,
    topologies: scenario.topologies,
    lines: scenario.lines ?? LINE_NAMES,
    description: scenario.description,
  }));
}
