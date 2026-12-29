import { lineNamed } from "../lib/server/lines";
import type { ModLoaderId } from "../lib/server/mod-targets";
import { requireEmbeddedArchive, requireModJar, requirePluginJar, requireServerJar } from "../lib/product";
import { errorMessage } from "../lib/util";
import { scenarioByName } from "../scenarios/index";
import type { MatrixJob } from "./plan";

export interface BuiltFileChecks {
  pluginJar: () => void;
  embeddedArchive: () => void;
  serverJar: () => void;
  modJar: (loader: ModLoaderId) => void;
  scenario: (name: string) => void;
}

const BUILT_FILES: BuiltFileChecks = {
  pluginJar: requirePluginJar,
  embeddedArchive: requireEmbeddedArchive,
  serverJar: requireServerJar,
  modJar: requireModJar,
  scenario: (name) => scenarioByName(name).requires?.(),
};

function problemOf(check: () => void): string[] {
  try {
    check();
    return [];
  } catch (error) {
    return [errorMessage(error)];
  }
}

export function requireBuiltFiles(jobs: readonly MatrixJob[], checks: BuiltFileChecks = BUILT_FILES): void {
  const loaders = new Set(jobs.map((job) => lineNamed(job.line).loader).filter((loader) => loader !== null));
  const problems = [
    ...(jobs.length > 0 ? [checks.pluginJar, checks.embeddedArchive].flatMap(problemOf) : []),
    ...(jobs.some((job) => job.needsServerJar) ? problemOf(checks.serverJar) : []),
    ...[...loaders].flatMap((loader) => problemOf(() => checks.modJar(loader))),
    ...[...new Set(jobs.flatMap((job) => job.scenarios))].flatMap((name) => problemOf(() => checks.scenario(name))),
  ];
  if (problems.length > 0) throw new Error(`the matrix cannot start:\n${problems.map((problem) => `- ${problem}`).join("\n")}`);
}
