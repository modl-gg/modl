import { CancelledError } from "./cancellation";
import type { Logger } from "./log";

export const INTERRUPTION_SIGNALS = ["SIGINT", "SIGTERM", "SIGHUP"] as const;
type InterruptionSignal = (typeof INTERRUPTION_SIGNALS)[number];

const SIGNAL_EXIT_CODES: Readonly<Record<InterruptionSignal, number>> = { SIGINT: 130, SIGTERM: 143, SIGHUP: 129 };
const REPEAT_SIGNAL_WINDOW_MS = 1_000;

export class SignalInterruption extends CancelledError {
  readonly signal: InterruptionSignal;

  constructor(signal: InterruptionSignal) {
    super(`interrupted by ${signal}`);
    this.signal = signal;
  }

  get exitCode(): number {
    return SIGNAL_EXIT_CODES[this.signal];
  }
}

function ignoreOutputErrors(): void {
  for (const stream of [process.stdout, process.stderr]) stream.on("error", () => undefined);
}

export function interruptOnSignal(interruption: AbortController, logger: Logger): () => void {
  let firstSignalAt: number | null = null;
  const interrupt = (signal: InterruptionSignal): void => {
    if (signal === "SIGHUP") ignoreOutputErrors();
    const now = Date.now();
    if (firstSignalAt !== null) {
      if (now - firstSignalAt >= REPEAT_SIGNAL_WINDOW_MS) process.exit(new SignalInterruption(signal).exitCode);
      return;
    }
    firstSignalAt = now;
    logger.warn(`${signal} received: stopping and tearing the environment down (send it again at least ${String(REPEAT_SIGNAL_WINDOW_MS / 1_000)} s later to exit at once)`);
    interruption.abort(new SignalInterruption(signal));
  };
  const listeners = INTERRUPTION_SIGNALS.map((signal) => ({ signal, listener: () => interrupt(signal) }));
  for (const { signal, listener } of listeners) process.on(signal, listener);
  return () => {
    for (const { signal, listener } of listeners) process.off(signal, listener);
  };
}
