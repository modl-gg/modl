import type { ConsoleProblem } from "../../lib/console/console-policy";
import type { LogMark } from "../../lib/console/logs";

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

export type JoinMarks = Readonly<Record<string, LogMark>>;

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
  private firstJoinInStep: JoinMarks | null = null;

  constructor(race: KnownJoinRace) {
    this.race = race;
  }

  refusal(username: string, reason: string, problems: readonly ConsoleProblem[]): ConsoleProblem | undefined {
    if (!this.race.symptom.test(reason)) return undefined;
    const evidence = this.unpaired(problems).at(0);
    if (evidence !== undefined) this.pair(evidence, `${username} refused with ${reason}; ${evidence.server}: ${evidence.message}`);
    return evidence;
  }

  joined(username: string, marks: JoinMarks): void {
    this.joinsInStep.push(username);
    this.firstJoinInStep ??= marks;
  }

  get firstJoinMarks(): JoinMarks | null {
    return this.firstJoinInStep;
  }

  tolerated(problems: readonly ConsoleProblem[], sinceFirstJoin: readonly ConsoleProblem[]): ConsoleProblem[] {
    const joined = this.joinsInStep.join(", ");
    const afterJoin = new Set(sinceFirstJoin.map(problemKey));
    for (const problem of this.unpaired(problems)) {
      if (afterJoin.has(problemKey(problem))) this.pair(problem, `${joined} joined; ${problem.server}: ${problem.message}`);
    }
    this.joinsInStep = [];
    this.firstJoinInStep = null;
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
