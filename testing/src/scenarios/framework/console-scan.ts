import type { ConsoleProblem } from "../../lib/console/console-policy";
import type { ConsoleWindow, LogCursors } from "../../lib/environment/environment";
import { sleep } from "../../lib/util";

const SETTLE_MS = 400;

export interface ScannedConsoles {
  cursorAll(): Promise<LogCursors>;
  reconcileLogs(): Promise<void>;
  consoleBetween(from: LogCursors, to: LogCursors, ignore: readonly RegExp[]): ConsoleWindow;
}

export class ConsoleScan {
  private readonly consoles: ScannedConsoles;
  private readonly settleMs: number;
  private scannedTo: LogCursors | null = null;

  constructor(consoles: ScannedConsoles, settleMs = SETTLE_MS) {
    this.consoles = consoles;
    this.settleMs = settleMs;
  }

  async start(): Promise<void> {
    if (this.scannedTo !== null) return;
    await this.consoles.reconcileLogs();
    this.scannedTo = await this.consoles.cursorAll();
  }

  async sinceLastScan(ignore: readonly RegExp[]): Promise<ConsoleProblem[]> {
    const to = await this.consoles.cursorAll();
    const { problems, unfinished } = this.consoles.consoleBetween(this.scannedTo ?? {}, to, ignore);
    if (problems.length > 0 || unfinished) return this.settledSinceLastScan(ignore);
    this.scannedTo = to;
    return [];
  }

  async settledSinceLastScan(ignore: readonly RegExp[]): Promise<ConsoleProblem[]> {
    await sleep(this.settleMs);
    await this.consoles.reconcileLogs();
    const to = await this.consoles.cursorAll();
    const { problems } = this.consoles.consoleBetween(this.scannedTo ?? {}, to, ignore);
    this.scannedTo = to;
    return problems;
  }
}
