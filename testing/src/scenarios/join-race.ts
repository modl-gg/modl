import type { ConsoleProblem } from "../lib/console-policy";

export interface KnownOccurrence {
  breakage: string;
  detail: string;
}

export interface KnownJoinRace {
  id: string;
  symptom: RegExp;
  console: RegExp;
  upstream: string;
  retries: number;
  occurred(detail: string): void;
}

export type JoinRaceSource = (record: (occurrence: KnownOccurrence) => void) => KnownJoinRace | null;

function problemKey(problem: ConsoleProblem): string {
  return `${problem.server}|${problem.ts}|${problem.message}`;
}

export function problemText(problem: ConsoleProblem): string {
  return [problem.message, ...problem.trace].join("\n");
}

export class JoinRaceLedger {
  readonly race: KnownJoinRace;
  private readonly paired = new Set<string>();
  private joinsInStep: string[] = [];

  constructor(race: KnownJoinRace) {
    this.race = race;
  }

  refusal(username: string, reason: string, problems: readonly ConsoleProblem[]): ConsoleProblem | undefined {
    if (!this.race.symptom.test(reason)) return undefined;
    const evidence = this.unpaired(problems).at(0);
    if (evidence !== undefined) this.pair(evidence, `${username} refused with ${reason}; ${evidence.server}: ${evidence.message}`);
    return evidence;
  }

  joined(username: string): void {
    this.joinsInStep.push(username);
  }

  tolerated(problems: readonly ConsoleProblem[]): ConsoleProblem[] {
    const joined = this.joinsInStep.join(", ");
    if (joined !== "") for (const problem of this.unpaired(problems)) this.pair(problem, `${joined} joined; ${problem.server}: ${problem.message}`);
    this.joinsInStep = [];
    return problems.filter((problem) => this.paired.has(problemKey(problem)));
  }

  private unpaired(problems: readonly ConsoleProblem[]): ConsoleProblem[] {
    return problems.filter((problem) => this.race.console.test(problemText(problem)) && !this.paired.has(problemKey(problem)));
  }

  private pair(problem: ConsoleProblem, detail: string): void {
    this.paired.add(problemKey(problem));
    this.race.occurred(detail);
  }
}
