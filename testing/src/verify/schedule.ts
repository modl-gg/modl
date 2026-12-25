export interface Gate {
  name: string;
  command: string;
  args: readonly string[];
  cwd: string;
  env?: Readonly<Record<string, string>>;
}

export interface Schedule {
  install: Gate | null;
  checks: readonly Gate[];
  panelBuild: Gate | null;
  java: Gate | null;
  docker: readonly Gate[];
}

export interface GateResult {
  gate: string;
  ok: boolean;
  seconds: number;
  failedTasks: string[];
}

export interface GateRun {
  results: GateResult[];
  notRun: string[];
}

export type VerifyMode = "full" | "e2e" | "quick";

export interface VerifyOutcome {
  mode: VerifyMode;
  run: GateRun;
  filesUnchanged: boolean;
  unmapped: readonly string[];
}

export function scheduledGates(schedule: Schedule): Gate[] {
  return [schedule.install, ...schedule.checks, schedule.panelBuild, schedule.java, ...schedule.docker].filter((gate) => gate !== null);
}

export async function runSchedule(schedule: Schedule, run: (gate: Gate) => Promise<GateResult>): Promise<GateRun> {
  const results: GateResult[] = [];
  const notRun: string[] = [];
  const attempt = async (gate: Gate | null): Promise<void> => {
    if (gate === null) return;
    if (results.every((result) => result.ok)) results.push(await run(gate));
    else notRun.push(gate.name);
  };
  const slowLane = async (): Promise<void> => {
    await attempt(schedule.panelBuild);
    await attempt(schedule.java);
    for (const gate of schedule.docker) await attempt(gate);
  };
  await attempt(schedule.install);
  await Promise.all([...schedule.checks.map(attempt), slowLane()]);
  return { results, notRun };
}

export function passed(run: GateRun): boolean {
  return run.notRun.length === 0 && run.results.every((result) => result.ok);
}

export function provesDiff(outcome: VerifyOutcome): boolean {
  return outcome.mode !== "quick" && passed(outcome.run) && outcome.filesUnchanged && outcome.unmapped.length === 0;
}

export function failedGradleTasks(output: string): string[] {
  const tasks = [...output.matchAll(/^> Task (\S+) FAILED$|Execution failed for task '([^']+)'/gm)].map((match) => match[1] ?? match[2] ?? "");
  return [...new Set(tasks)].sort();
}
