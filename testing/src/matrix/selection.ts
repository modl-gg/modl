import { COVERED_TIERS, isMatrixTier, leftToLoadTier, LOAD_TIER, MATRIX_TIERS, matrixJobs, plannedScenarios, type JobTimings, type MatrixJob, type MatrixTier, type PlannedScenario, type Wanted } from "./plan";
import { notCoveredNotice } from "./report";
import { carriedPasses, failedPlaces, placeKey, type CarriedPass, type FailedPlaces, type SavedRun } from "./saved-runs";

export const DEFAULT_TIER: MatrixTier = "quick";
export const ALL_TIERS = "all";
const LIST = new Intl.ListFormat("en");

export type SavedResultsUse = "rerun-failed" | "carry-passes";

export interface MatrixRequest {
  tiers: readonly MatrixTier[];
  only: readonly string[] | null;
  lines: readonly string[] | null;
  savedResults: SavedResultsUse | null;
}

export interface MatrixRequestText {
  tier: string | undefined;
  only: string | undefined;
  lines: string | undefined;
  failed: boolean;
  continue: boolean;
}

export interface MatrixHistory {
  runs: readonly SavedRun[];
  inputs: string | null;
  now: number;
}

export interface SelectedJobs {
  jobs: MatrixJob[];
  partial: boolean;
  notCovered: string | null;
  carried: CarriedPass[];
}

interface ChosenPlaces {
  places: readonly PlannedScenario[];
  failed: FailedPlaces | null;
  carried: CarriedPass[];
}

function namesIn(flag: string, text: string): string[] {
  const names = [...new Set(text.split(",").map((name) => name.trim()).filter((name) => name !== ""))];
  if (names.length === 0) throw new Error(`${flag} needs at least one name`);
  return names;
}

function tierNamed(name: string): MatrixTier {
  if (!isMatrixTier(name)) throw new Error(`--tier must be one of ${MATRIX_TIERS.join(", ")}, or ${ALL_TIERS} (${COVERED_TIERS.join(",")}), not ${name}`);
  return name;
}

function tiersIn(text: string): MatrixTier[] {
  const tiers = [...new Set(namesIn("--tier", text).flatMap((name) => (name === ALL_TIERS ? COVERED_TIERS : [tierNamed(name)])))];
  const combinable = new Set<MatrixTier>(COVERED_TIERS);
  if (tiers.length > 1 && !tiers.every((tier) => combinable.has(tier))) throw new Error(`--tier ${tiers.join(",")}: only ${LIST.format(COVERED_TIERS)} can share a run`);
  return tiers;
}

function savedResultsUse(text: MatrixRequestText, tiers: readonly MatrixTier[]): SavedResultsUse | null {
  if (text.failed && text.continue) throw new Error("--failed runs what did not pass on any build, --continue keeps what passed on this build; use one of them");
  if (text.continue && tiers.includes(LOAD_TIER)) throw new Error(`--tier ${LOAD_TIER} measures performance, so it takes no result from an earlier run; leave --continue out`);
  if (text.failed) return "rerun-failed";
  return text.continue ? "carry-passes" : null;
}

export function matrixRequest(text: MatrixRequestText): MatrixRequest {
  const tiers = tiersIn(text.tier ?? DEFAULT_TIER);
  return {
    tiers,
    only: text.only === undefined ? null : namesIn("--only", text.only),
    lines: text.lines === undefined ? null : namesIn("--lines", text.lines),
    savedResults: savedResultsUse(text, tiers),
  };
}

function tierFlag(request: MatrixRequest): string {
  return `--tier ${request.tiers.join(",")}`;
}

function requirePlanned(request: MatrixRequest, flag: string, names: readonly string[] | null, planned: readonly string[]): void {
  const valid = new Set(planned);
  const unknown = (names ?? []).filter((name) => !valid.has(name));
  if (unknown.length > 0) throw new Error(`${flag}: ${tierFlag(request)} does not run ${LIST.format(unknown)} (valid: ${[...valid].sort().join(", ")})`);
}

function filteredPlaces(request: MatrixRequest, planned: readonly PlannedScenario[]): PlannedScenario[] {
  requirePlanned(request, "--only", request.only, planned.map(({ scenario }) => scenario));
  requirePlanned(request, "--lines", request.lines, planned.map(({ line }) => line));
  const places = planned.filter(({ scenario, line }) => (request.only?.includes(scenario) ?? true) && (request.lines?.includes(line) ?? true));
  if (places.length === 0) throw new Error(`${tierFlag(request)} runs none of the scenarios of --only on the lines of --lines`);
  return places;
}

function withoutResultNotice({ withoutResult }: FailedPlaces): string[] {
  return withoutResult === 0 ? [] : [`${String(withoutResult)} planned scenario places without a saved result are left out (run them without --failed)`];
}

function requireFailed(request: MatrixRequest, places: readonly PlannedScenario[], failed: FailedPlaces): void {
  if (failed.withoutResult === places.length) throw new Error(`--failed: no saved run holds a result for what ${tierFlag(request)} would run here`);
  if (failed.places.length === 0) {
    throw new Error([`--failed: nothing that ${tierFlag(request)} would run here failed in the saved runs`, ...withoutResultNotice(failed)].join("; "));
  }
}

function chosenPlaces(request: MatrixRequest, planned: readonly PlannedScenario[], history: MatrixHistory): ChosenPlaces {
  const places = filteredPlaces(request, planned);
  switch (request.savedResults) {
    case null:
      return { places, failed: null, carried: [] };
    case "rerun-failed": {
      const failed = failedPlaces(places, history.runs);
      requireFailed(request, places, failed);
      return { places: failed.places, failed, carried: [] };
    }
    case "carry-passes": {
      const carried = carriedPasses(places, history.runs, history.inputs, history.now);
      const passed = new Set(carried.map(({ place, result }) => placeKey({ scenario: result.scenario, place })));
      return { places: places.filter((entry) => !passed.has(placeKey(entry))), failed: null, carried };
    }
  }
}

function partialNotice(request: MatrixRequest, failed: FailedPlaces | null): string | null {
  const limits = [
    ...(request.only === null ? [] : [`only ${LIST.format(request.only)}`]),
    ...(request.lines === null ? [] : [`only on ${LIST.format(request.lines)}`]),
    ...(failed === null ? [] : [`only what did not pass in ${LIST.format(failed.runs)}`, ...withoutResultNotice(failed)]),
  ];
  return limits.length === 0 ? null : `Partial: ${limits.join("; ")}.`;
}

export function selectJobs(request: MatrixRequest, timings: JobTimings, history: MatrixHistory): SelectedJobs {
  const jobsOf = (wanted?: Wanted) => request.tiers.flatMap((tier) => matrixJobs(tier, timings, wanted));
  const { places, failed, carried } = chosenPlaces(request, plannedScenarios(jobsOf()), history);
  const chosen = new Set(places.map(placeKey));
  const partial = partialNotice(request, failed);
  return {
    jobs: jobsOf((planned) => chosen.has(placeKey(planned))),
    partial: partial !== null,
    notCovered: partial ?? notCoveredNotice(leftToLoadTier(request.tiers, timings)),
    carried,
  };
}
