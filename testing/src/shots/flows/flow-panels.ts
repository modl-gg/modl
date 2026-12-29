import type { DockerResources } from "../../lib/docker/docker";

const MAX_PANELS = 4;
const CPUS_PER_PANEL = 2;
const MEMORY_PER_PANEL_MB = 2048;
const MAX_REPEATED_FLOWS = 5;

export function flowPanelCount(resources: DockerResources, flows: number): number {
  const fitting = Math.min(MAX_PANELS, Math.floor(resources.cpus / CPUS_PER_PANEL), Math.floor(resources.memoryMb / MEMORY_PER_PANEL_MB));
  return Math.min(Math.max(1, fitting), Math.max(1, flows));
}

export interface FlowResult {
  name: string;
  ok: boolean;
  seconds: number;
  panel: string;
  error?: string;
  screenshot?: string;
}

export interface FlowRun {
  first: readonly FlowResult[];
  alone: readonly FlowResult[];
  notRun: readonly string[];
  panelProblems: readonly string[];
}

export function flowsToRepeat(first: readonly FlowResult[]): string[] {
  const failed = first.filter((result) => !result.ok).map((result) => result.name);
  return failed.length > MAX_REPEATED_FLOWS ? [] : failed;
}

export function flowsPassed(run: FlowRun): boolean {
  return run.first.every((result) => result.ok) && run.notRun.length === 0 && run.panelProblems.length === 0;
}

function resultText(result: FlowResult, screenshotName: (path: string) => string): string {
  const detail = result.error === undefined ? "" : `: ${result.error}`;
  const picture = result.screenshot === undefined ? "" : ` ([screenshot](${screenshotName(result.screenshot)}))`;
  return `${result.ok ? "passed" : "**FAILED**"} ${result.name} (${String(result.seconds)} s, panel ${result.panel})${detail}${picture}`;
}

export function flowReport(run: FlowRun, screenshotName: (path: string) => string): string {
  const failed = run.first.filter((result) => !result.ok).length;
  const results = run.first.flatMap((result) => [
    `- ${resultText(result, screenshotName)}`,
    ...run.alone.filter((again) => again.name === result.name).map((again) => `  - again, alone on a fresh panel: ${resultText(again, screenshotName)}`),
  ]);
  return [
    "# Panel flows",
    "",
    ...results,
    ...run.notRun.map((name) => `- **NOT RUN** ${name}`),
    ...run.panelProblems.map((problem) => `- **PANEL FAILED** ${problem}`),
    ...(failed > MAX_REPEATED_FLOWS ? ["", `${String(failed)} flows failed. Failed flows run again only when at most ${String(MAX_REPEATED_FLOWS)} failed, so none did.`] : []),
    "",
  ].join("\n");
}
