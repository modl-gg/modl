import assert from "node:assert/strict";
import test from "node:test";
import { interruptOnSignal, SignalInterruption } from "./interruption";
import type { Logger } from "./log";

const SIGNALS = ["SIGINT", "SIGTERM", "SIGHUP"] as const;

function recordingLogger(lines: string[]): Logger {
  const record = (message: string): void => {
    lines.push(message);
  };
  return { debug: record, info: record, warn: record, error: record };
}

function listenerCounts(): number[] {
  return SIGNALS.map((signal) => process.listenerCount(signal));
}

await test("each interruption signal has the exit code a shell gives it", () => {
  assert.deepEqual(SIGNALS.map((signal) => new SignalInterruption(signal).exitCode), [130, 143, 129]);
});

await test("the first signal aborts once with its interruption, and releasing removes every listener", () => {
  const before = listenerCounts();
  const interruption = new AbortController();
  const lines: string[] = [];
  const release = interruptOnSignal(interruption, recordingLogger(lines));
  assert.deepEqual(listenerCounts(), before.map((count) => count + 1));

  process.emit("SIGTERM", "SIGTERM");
  process.emit("SIGINT", "SIGINT");

  const reason: unknown = interruption.signal.reason;
  assert.ok(reason instanceof SignalInterruption);
  assert.equal(reason.signal, "SIGTERM");
  assert.equal(lines.length, 1);

  release();
  assert.deepEqual(listenerCounts(), before);
});
