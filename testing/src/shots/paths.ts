import { join } from "node:path";
import { HARNESS_ROOT, REPORTS_DIR } from "../lib/paths";

export const SHOTS_HOME = join(HARNESS_ROOT, ".shots");
export const SHOTS_RUNTIME = join(SHOTS_HOME, "runtime");
export const SHOTS_DATASETS = join(SHOTS_HOME, "datasets");
export const SHOTS_BASELINE = join(SHOTS_HOME, "baseline");
export const SHOTS_ASSETS = join(SHOTS_HOME, "assets");

export interface PanelPaths {
  root: string;
  data: string;
  clock: string;
  identity: string;
  composeFile: string;
}

export function panelPaths(panel: string): PanelPaths {
  const root = join(SHOTS_RUNTIME, panel);
  return { root, data: join(root, "data"), clock: join(root, "clock"), identity: join(root, "identity"), composeFile: join(root, "compose.yml") };
}

export const REVIEW_DIR = join(REPORTS_DIR, "review");
export const REVIEW_INCOMING = join(REVIEW_DIR, "incoming");
export const REVIEW_CURRENT = join(REVIEW_DIR, "current");
export const REVIEW_DIFF = join(REVIEW_DIR, "diff");
export const REVIEW_STATE = join(REVIEW_DIR, "state.json");
export const REVIEW_FEEDBACK = join(REVIEW_DIR, "feedback.md");
