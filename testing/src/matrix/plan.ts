import { SetupPhases } from "../lib/contract/contract";
import { LINES, lineTopologies, type PlatformLine } from "../lib/server/lines";
import { MOD_LOADERS, type ModLoaderId } from "../lib/server/mod-targets";
import type { TimingPlace } from "./scenario-timings";
import { NEWEST_TESTED_JAVA } from "../lib/server/java-runtime";
import { DEFAULT_LINE, DEFAULT_REMOTE_BACKEND, REMOTE_BACKEND_KINDS, type LineName, type TopologyName, type UpOptions, type VoicePlugin } from "../lib/environment/state";
import { corePlatform, dataHost, TOPOLOGIES, topologyMemoryMegabytes } from "../lib/topology/index";
import { upOptions, type UpRequest } from "../lib/environment/up-request";
import { voiceHostUnavailable } from "../lib/voice/hosts";
import { alts } from "../scenarios/punishment/alts";
import { banKick } from "../scenarios/punishment/ban-kick";
import { commandErrors } from "../scenarios/server/command-errors";
import { consoleAllowlist } from "../scenarios/server/console-allowlist";
import { notApplicableReason, type Isolation, type Scenario } from "../scenarios/framework/framework";
import { gui } from "../scenarios/staff/gui";
import { SCENARIOS } from "../scenarios/index";
import { memberKeyScope } from "../scenarios/server/member-key-scope";
import { muteChat } from "../scenarios/punishment/mute-chat";
import { wrongMemberApiKey } from "../scenarios/server/negative";
import { networkMembers } from "../scenarios/server/network-members";
import { panelLinkLogin } from "../scenarios/panel/panel-link-login";
import { reloadTwice } from "../scenarios/server/reload-twice";
import { report } from "../scenarios/staff/report";
import { setupWizard } from "../scenarios/panel/setup";
import { smoke } from "../scenarios/server/smoke";
import { voiceMute, voiceMuteExpiry } from "../scenarios/voice/voice-mute";
import { whitelist } from "../scenarios/server/whitelist";

export const COVERED_TIERS = ["full", ...MOD_LOADERS] as const;
export const SUITE_TIERS = ["quick", "ci", ...COVERED_TIERS] as const;
export type SuiteTier = (typeof SUITE_TIERS)[number];
export const LOAD_TIER = "load";
export const MATRIX_TIERS = [...SUITE_TIERS, LOAD_TIER] as const;
export type MatrixTier = (typeof MATRIX_TIERS)[number];

export function isMatrixTier(value: string): value is MatrixTier {
  return MATRIX_TIERS.some((tier) => tier === value);
}

export interface StageRequest extends Omit<UpRequest, "topology" | "line" | "fresh"> {
  claim?: boolean;
}

export interface Stage {
  topology: TopologyName;
  line: LineName;
  request: StageRequest;
  scenarios: readonly Scenario[] | null;
}

export interface TierPlan {
  reference: LineName;
  stages: readonly Stage[];
}

export interface MatrixJob {
  id: string;
  place: string;
  topology: TopologyName;
  line: LineName;
  timingPlace: TimingPlace;
  bootPlace: TimingPlace;
  scenarios: string[];
  flags: string[];
  estimateSeconds: number;
  memoryMb: number;
  needsServerJar: boolean;
  exclusive: Isolation | null;
  retryFailed: boolean;
}

export interface PlannedScenario {
  scenario: string;
  place: string;
  line: LineName;
}

export type Wanted = (planned: PlannedScenario) => boolean;

const EVERY_PLACE: Wanted = () => true;

export interface PlannedJobs {
  suites: MatrixJob[];
  load: MatrixJob[];
}

export interface JobTimings {
  scenarioSeconds(scenario: string, place: TimingPlace): number;
  bootSeconds(place: TimingPlace): number;
}

const QUICK_STANDALONE: readonly Scenario[] = [smoke, banKick, whitelist, muteChat, gui, report, commandErrors, alts, panelLinkLogin, consoleAllowlist, reloadTwice];
const QUICK_NETWORK: readonly Scenario[] = [networkMembers, memberKeyScope, wrongMemberApiKey, commandErrors];
const QUICK_VOICE: readonly Scenario[] = [voiceMute, voiceMuteExpiry];
const SVC = { voice: "svc" } as const satisfies StageRequest;
const PLASMO = { voice: "plasmo" } as const satisfies StageRequest;
const REFERENCE_LINE: LineName = DEFAULT_LINE;
const BUNGEE_PLASMO_LINE: LineName = "1.21";
export const PRESET_OWNER = "owner@modl.test";
const DEFERRED: StageRequest = { deferSetup: true };
export const SHARD_TARGET_SECONDS = 1200;
const JOB_HEADROOM_MB = 512;

function covered(topology: TopologyName, line: LineName, request: StageRequest): Stage {
  return { topology, line, request, scenarios: null };
}

function listed(topology: TopologyName, line: LineName, request: StageRequest, scenarios: readonly Scenario[]): Stage {
  return { topology, line, request, scenarios };
}

function fullTierStages(line: PlatformLine): Stage[] {
  switch (line.matrix) {
    case "current":
      return lineTopologies(line).map((topology) => covered(topology, line.name, DEFERRED));
    case "legacy":
      return lineTopologies(line).map((topology) => covered(topology, line.name, {}));
    case "mod":
      return [];
  }
}

function otherBackendStages(): Stage[] {
  return REMOTE_BACKEND_KINDS.filter((backend) => backend !== DEFAULT_REMOTE_BACKEND).map((backend) => covered("remote", REFERENCE_LINE, { ...DEFERRED, backend }));
}

function newestJavaStage(): Stage {
  return listed("standalone", REFERENCE_LINE, { java: String(NEWEST_TESTED_JAVA) }, [smoke]);
}

const VOICE_TOPOLOGIES: Record<PlatformLine["matrix"], readonly TopologyName[]> = {
  current: ["standalone", "network"],
  legacy: ["remote", "network-bungee"],
  mod: ["standalone", "network"],
};

function voiceStages(line: PlatformLine, plugins: readonly { voice: VoicePlugin }[], request: StageRequest): Stage[] {
  const topologies = VOICE_TOPOLOGIES[line.matrix].filter((topology) => lineTopologies(line).includes(topology));
  return topologies.flatMap((topology) => {
    const options = upOptions({ topology, line: line.name });
    return plugins
      .filter((plugin) => voiceHostUnavailable({ ...options, voice: plugin.voice }) === null)
      .map((plugin) => covered(topology, line.name, { ...request, ...plugin }));
  });
}

function fullVoiceStages(line: PlatformLine): Stage[] {
  switch (line.matrix) {
    case "current":
      return voiceStages(line, line.name === REFERENCE_LINE ? [SVC, PLASMO] : [SVC], DEFERRED);
    case "legacy":
      return voiceStages(line, [SVC], {});
    case "mod":
      return [];
  }
}

function bungeePlasmoStages(): Stage[] {
  const options = upOptions({ topology: "network-bungee", line: BUNGEE_PLASMO_LINE });
  return voiceHostUnavailable({ ...options, ...PLASMO }) === null ? [covered("network-bungee", BUNGEE_PLASMO_LINE, { ...DEFERRED, ...PLASMO })] : [];
}

function fullPlan(): TierPlan {
  return {
    reference: REFERENCE_LINE,
    stages: [
      ...LINES.flatMap(fullTierStages),
      ...LINES.flatMap(fullVoiceStages),
      ...bungeePlasmoStages(),
      ...otherBackendStages(),
      newestJavaStage(),
    ],
  };
}

const MOD_PROXY_TOPOLOGIES: readonly TopologyName[] = ["network", "remote"];

function modPlan(loader: ModLoaderId): TierPlan {
  const lines = LINES.filter((line) => line.loader === loader);
  const newest = lines.at(-1);
  if (newest === undefined) throw new Error(`no ${loader} lines are defined`);
  const stages: Stage[] = lines.map((line) => covered("standalone", line.name, DEFERRED));
  for (const topology of MOD_PROXY_TOPOLOGIES) {
    const supporting = lines.filter((line) => lineTopologies(line).includes(topology)).map((line) => line.name);
    for (const line of new Set([supporting.at(0), supporting.at(-1)])) if (line !== undefined) stages.push(covered(topology, line, DEFERRED));
  }
  stages.push(...voiceStages(newest, [SVC, PLASMO], DEFERRED));
  return { reference: newest.name, stages };
}

export function tierPlan(tier: SuiteTier): TierPlan {
  switch (tier) {
    case "full":
      return fullPlan();
    case "fabric":
    case "neoforge":
    case "forge":
      return modPlan(tier);
    case "ci":
      return {
        reference: REFERENCE_LINE,
        stages: [listed("standalone", REFERENCE_LINE, {}, QUICK_STANDALONE), listed("standalone", REFERENCE_LINE, SVC, QUICK_VOICE)],
      };
    case "quick":
      return {
        reference: REFERENCE_LINE,
        stages: [
          listed("standalone", REFERENCE_LINE, {}, QUICK_STANDALONE),
          listed("network", REFERENCE_LINE, {}, QUICK_NETWORK),
          listed("standalone", REFERENCE_LINE, SVC, QUICK_VOICE),
          listed("network", REFERENCE_LINE, SVC, QUICK_VOICE),
        ],
      };
  }
}

export function stageOptions(stage: Stage, request: StageRequest = stage.request): UpOptions {
  return upOptions({ ...request, topology: stage.topology, line: stage.line });
}

export function stageFlags(request: StageRequest): string[] {
  return [
    ...(request.deferSetup === true ? ["--defer-setup"] : []),
    ...(request.claim === true ? ["--claim"] : []),
    ...(request.backend === undefined ? [] : ["--backend", request.backend]),
    ...(request.adminEmail === undefined ? [] : ["--admin-email", request.adminEmail]),
    ...(request.java === undefined ? [] : ["--java", request.java]),
    ...(request.voice === undefined ? [] : ["--voice", request.voice]),
  ];
}

function requestNames(request: StageRequest): string[] {
  return [
    ...(request.backend === undefined ? [] : [`backend-${request.backend}`]),
    ...(request.java === undefined ? [] : [`java${request.java}`]),
    ...(request.voice === undefined ? [] : [`voice-${request.voice}`]),
    ...(request.deferSetup === true ? ["defer-setup"] : []),
    ...(request.claim === true ? ["claimed"] : []),
    ...(request.adminEmail === undefined ? [] : ["admin-email"]),
  ];
}

function jobId(stage: Stage, request: StageRequest, detail: string | null): string {
  return [stage.topology, stage.line, ...(detail === null ? [] : [detail]), ...requestNames(request)].join("-");
}

function claimedStart(request: StageRequest): StageRequest {
  return request.deferSetup === true ? { ...request, deferSetup: false, claim: true } : request;
}

function placeWith(stage: Stage, variant: readonly string[]): TimingPlace {
  return { topology: stage.topology, line: stage.line, variant: variant.length === 0 ? null : variant.join("+") };
}

function serverVariant(request: StageRequest): string[] {
  return [
    ...(request.backend === undefined ? [] : [request.backend]),
    ...(request.java === undefined ? [] : [`java${request.java}`]),
    ...(request.voice === undefined ? [] : [`voice-${request.voice}`]),
  ];
}

function timingPlace(stage: Stage, request: StageRequest): TimingPlace {
  return placeWith(stage, serverVariant(request));
}

function bootPlace(stage: Stage, request: StageRequest): TimingPlace {
  return placeWith(stage, [...serverVariant(request), ...(request.deferSetup === true ? [] : ["claimed"])]);
}

export function isDedicatedSetup(scenario: Scenario): boolean {
  return scenario.setupPhase !== undefined && scenario !== setupWizard;
}

function dedicatedRequest(stage: Stage, scenario: Scenario): StageRequest {
  return scenario.setupPhase === SetupPhases.ownerSignIn ? { ...stage.request, adminEmail: PRESET_OWNER } : stage.request;
}

export function placeOf(stage: Stage): string {
  return [stage.topology, stage.line, ...requestNames(stage.request)].join("@");
}

function placeGroup(scenario: Scenario, stage: Stage, options: UpOptions): string {
  switch (scenario.coverage.topologies) {
    case "every":
      return placeOf(stage);
    case "one-per-core-platform":
      return corePlatform(options);
    case "one-per-voice-host":
      return `${stage.line}@${corePlatform(options)}+${options.voice}`;
    case "one-per-backend":
      return `${stage.line}@${dataHost(options)}`;
    case "one":
      return stage.line;
  }
}

export function stageServes(scenario: Scenario, options: UpOptions): boolean {
  return notApplicableReason(scenario, options) === null && (scenario.voice !== undefined) === (options.voice !== "none");
}

export function coveredPlaces(scenario: Scenario, plan: TierPlan, candidates: readonly Stage[], request: (stage: Stage) => StageRequest): Set<string> {
  const chosen = new Map<string, Stage>();
  for (const stage of candidates) {
    if (scenario.coverage.lines === "reference" && stage.line !== plan.reference) continue;
    const options = stageOptions(stage, request(stage));
    if (!stageServes(scenario, options)) continue;
    const group = placeGroup(scenario, stage, options);
    const current = chosen.get(group);
    if (current === undefined || scenario.topologies.indexOf(stage.topology) < scenario.topologies.indexOf(current.topology)) chosen.set(group, stage);
  }
  return new Set([...chosen.values()].map(placeOf));
}

export function splitIntoParts<T>(pool: readonly T[], seconds: (item: T) => number, targetSeconds: number, name: (item: T) => string, firstPartSeconds = 0): T[][] {
  const total = pool.reduce((sum, item) => sum + seconds(item), firstPartSeconds);
  const parts = Array.from({ length: Math.max(1, Math.ceil(total / targetSeconds)) }, (_, index) => ({ seconds: index === 0 ? firstPartSeconds : 0, items: new Array<T>() }));
  const byLength = [...pool].sort((left, right) => seconds(right) - seconds(left) || name(left).localeCompare(name(right)));
  for (const item of byLength) {
    const lightest = parts.reduce((best, part) => (part.seconds < best.seconds ? part : best));
    lightest.items.push(item);
    lightest.seconds += seconds(item);
  }
  const order = (item: T) => pool.indexOf(item);
  return parts.map((part) => part.items.sort((left, right) => order(left) - order(right)));
}

class JobPlanner {
  private readonly plan: TierPlan;
  private readonly timings: JobTimings;
  private readonly wanted: Wanted;
  private readonly coveredStages: readonly Stage[];
  private readonly deferredStages: readonly Stage[];

  constructor(plan: TierPlan, timings: JobTimings, wanted: Wanted) {
    this.plan = plan;
    this.timings = timings;
    this.wanted = wanted;
    this.coveredStages = plan.stages.filter((stage) => stage.scenarios === null);
    this.deferredStages = this.coveredStages.filter((stage) => stage.request.deferSetup === true);
  }

  jobs(): PlannedJobs {
    this.requireEveryScenarioPlaced();
    return {
      suites: [...this.plan.stages.flatMap((stage) => this.suiteJobs(stage)), ...this.dedicatedSetupJobs()],
      load: this.coveredStages.flatMap((stage) => this.loadJobs(stage)),
    };
  }

  private requireEveryScenarioPlaced(): void {
    const unplaced = SCENARIOS.filter((scenario) => {
      if (scenario === setupWizard) return false;
      const dedicated = isDedicatedSetup(scenario);
      const candidates = dedicated ? this.deferredStages : this.coveredStages;
      const request = (stage: Stage) => (dedicated ? dedicatedRequest(stage, scenario) : stage.request);
      const applicable = candidates.some((stage) => stageServes(scenario, stageOptions(stage, request(stage))));
      return applicable && coveredPlaces(scenario, this.plan, candidates, request).size === 0;
    });
    if (unplaced.length > 0) throw new Error(`these scenarios apply to the plan but its coverage gives them no place: ${unplaced.map((scenario) => scenario.name).join(", ")}`);
  }

  private wantedAt(stage: Stage, scenarios: readonly Scenario[]): Scenario[] {
    const place = placeOf(stage);
    return scenarios.filter((scenario) => this.wanted({ scenario: scenario.name, place, line: stage.line }));
  }

  private scenariosAt(stage: Stage): Scenario[] {
    const place = placeOf(stage);
    return this.wantedAt(stage, SCENARIOS.filter((scenario) => scenario.setupPhase === undefined && coveredPlaces(scenario, this.plan, this.coveredStages, (candidate) => candidate.request).has(place)));
  }

  private suiteJobs(stage: Stage): MatrixJob[] {
    if (stage.scenarios !== null) {
      const listedHere = this.wantedAt(stage, stage.scenarios);
      return listedHere.length === 0 ? [] : [this.job(stage, stage.request, listedHere, null)];
    }
    const options = stageOptions(stage);
    const timing = timingPlace(stage, stage.request);
    const seconds = (scenario: Scenario) => this.timings.scenarioSeconds(scenario.name, timing);
    const wizard = options.deferSetup && notApplicableReason(setupWizard, options) === null ? this.wantedAt(stage, [setupWizard]) : [];
    const wizardSeconds = wizard.reduce((sum, scenario) => sum + seconds(scenario), 0);
    const shared = this.scenariosAt(stage).filter((scenario) => scenario.exclusive === undefined);
    const parts = splitIntoParts(shared, seconds, SHARD_TARGET_SECONDS, (scenario) => scenario.name, wizardSeconds)
      .map((part, index) => index === 0 && wizard.length > 0
        ? { request: stage.request, scenarios: [...wizard, ...part] }
        : { request: claimedStart(stage.request), scenarios: part })
      .filter((part) => part.scenarios.length > 0);
    return parts.map((part, index) => this.job(stage, part.request, part.scenarios, parts.length === 1 ? null : `part${String(index + 1)}`));
  }

  private loadJobs(stage: Stage): MatrixJob[] {
    return this.scenariosAt(stage).filter((scenario) => scenario.exclusive !== undefined)
      .map((scenario) => this.job(stage, claimedStart(stage.request), [scenario], scenario.name));
  }

  private dedicatedSetupJobs(): MatrixJob[] {
    return SCENARIOS.filter(isDedicatedSetup).flatMap((scenario) => {
      const places = coveredPlaces(scenario, this.plan, this.deferredStages, (stage) => dedicatedRequest(stage, scenario));
      return this.deferredStages
        .filter((stage) => places.has(placeOf(stage)) && this.wantedAt(stage, [scenario]).length > 0)
        .map((stage) => this.job(stage, dedicatedRequest(stage, scenario), [scenario], scenario.name));
    });
  }

  private job(stage: Stage, request: StageRequest, scenarios: readonly Scenario[], detail: string | null): MatrixJob {
    const place = timingPlace(stage, request);
    const boot = bootPlace(stage, request);
    const options = stageOptions(stage, request);
    const exclusive = scenarios.find((scenario) => scenario.exclusive !== undefined)?.exclusive ?? null;
    const estimateSeconds = this.timings.bootSeconds(boot) + scenarios.reduce((sum, scenario) => sum + this.timings.scenarioSeconds(scenario.name, place), 0);
    return {
      id: jobId(stage, request, detail),
      place: placeOf(stage),
      topology: stage.topology,
      line: stage.line,
      timingPlace: place,
      bootPlace: boot,
      scenarios: scenarios.map((scenario) => scenario.name),
      flags: stageFlags(request),
      estimateSeconds: Math.round(estimateSeconds),
      memoryMb: topologyMemoryMegabytes(options) + JOB_HEADROOM_MB,
      needsServerJar: TOPOLOGIES[stage.topology].needsServerJar(options),
      exclusive,
      retryFailed: exclusive !== "load",
    };
  }
}

export function plannedJobs(tier: SuiteTier, timings: JobTimings, wanted: Wanted = EVERY_PLACE): PlannedJobs {
  return new JobPlanner(tierPlan(tier), timings, wanted).jobs();
}

export function matrixJobs(tier: MatrixTier, timings: JobTimings, wanted: Wanted = EVERY_PLACE): MatrixJob[] {
  return tier === LOAD_TIER ? COVERED_TIERS.flatMap((suiteTier) => plannedJobs(suiteTier, timings, wanted).load) : plannedJobs(tier, timings, wanted).suites;
}

export function plannedScenarios(jobs: readonly MatrixJob[]): PlannedScenario[] {
  return jobs.flatMap(({ scenarios, place, line }) => scenarios.map((scenario) => ({ scenario, place, line })));
}

export interface OutsideTiers {
  scenario: string;
  reason: string;
}

export function outsideEveryTier(): OutsideTiers[] {
  return SCENARIOS.flatMap((scenario) => (scenario.outsideTiers === undefined ? [] : [{ scenario: scenario.name, reason: scenario.outsideTiers }]));
}

export function leftToLoadTier(tiers: readonly MatrixTier[], timings: JobTimings): string[] {
  return [...new Set(tiers.flatMap((tier) => (tier === LOAD_TIER ? [] : plannedJobs(tier, timings).load.flatMap((job) => job.scenarios))))];
}
