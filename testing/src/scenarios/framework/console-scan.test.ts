import assert from "node:assert/strict";
import test from "node:test";
import type { ConsoleProblem } from "../../lib/console/console-policy";
import type { ConsoleWindow, LogCursors } from "../../lib/environment/environment";
import { LogStreamError } from "../../lib/console/log-source";
import { ConsoleScan, type ScannedConsoles } from "./console-scan";

const SERVER = "paper";

class FakeConsoles implements ScannedConsoles {
  readonly printed: string[] = [];
  undelivered: string[] = [];
  failure: string | null = null;
  reads = 0;

  async cursorAll(): Promise<LogCursors> {
    if (this.failure !== null) return Promise.reject(new LogStreamError(this.failure));
    return Promise.resolve({ [SERVER]: this.printed.length });
  }

  async reconcileLogs(): Promise<void> {
    this.reads += 1;
    this.printed.push(...this.undelivered);
    this.undelivered = [];
    return Promise.resolve();
  }

  consoleBetween(from: LogCursors, to: LogCursors, ignore: readonly RegExp[]): ConsoleWindow {
    const lines = this.printed.slice(from[SERVER] ?? 0, to[SERVER] ?? 0);
    const problems = lines.filter((line) => line.startsWith("ERROR") && !ignore.some((pattern) => pattern.test(line)))
      .map((message): ConsoleProblem => ({ server: SERVER, ts: "", level: "ERROR", message, trace: [] }));
    return { problems, unfinished: lines.at(-1)?.startsWith("WARN") === true };
  }
}

function messages(problems: readonly ConsoleProblem[]): string[] {
  return problems.map((problem) => problem.message);
}

async function scanOf(consoles: FakeConsoles): Promise<ConsoleScan> {
  const scan = new ConsoleScan(consoles, 1);
  await scan.start();
  return scan;
}

await test("a quiet console is scanned without a wait or another full read, and only once", async () => {
  const consoles = new FakeConsoles();
  consoles.printed.push("ERROR before the scan");
  const scan = await scanOf(consoles);
  consoles.printed.push("INFO");
  assert.deepEqual(await scan.sinceLastScan([]), []);
  assert.equal(consoles.reads, 1);
});

await test("a line that arrives after a scan is in the next one", async () => {
  const consoles = new FakeConsoles();
  const scan = await scanOf(consoles);
  assert.deepEqual(await scan.sinceLastScan([]), []);
  consoles.printed.push("ERROR late");
  assert.deepEqual(messages(await scan.sinceLastScan([])), ["ERROR late"]);
  assert.deepEqual(await scan.sinceLastScan([]), []);
});

await test("a problem or a warning that may still grow is read again in full", async () => {
  const consoles = new FakeConsoles();
  const scan = await scanOf(consoles);
  consoles.printed.push("WARN might be the start of a stack trace");
  consoles.undelivered = ["ERROR rest"];
  assert.deepEqual(messages(await scan.sinceLastScan([])), ["ERROR rest"]);
  assert.equal(consoles.reads, 2);
});

await test("a settled scan finds lines the follower did not deliver and drops only expected ones", async () => {
  const consoles = new FakeConsoles();
  const scan = await scanOf(consoles);
  consoles.undelivered = ["ERROR expected", "ERROR other"];
  assert.deepEqual(messages(await scan.settledSinceLastScan([/expected/])), ["ERROR other"]);
});

await test("a console that cannot be read fails the scan, and its lines are still there for the next one", async () => {
  const consoles = new FakeConsoles();
  const scan = await scanOf(consoles);
  consoles.printed.push("ERROR unseen");
  consoles.failure = "docker logs failed";
  await assert.rejects(scan.sinceLastScan([]), /docker logs failed/);
  consoles.failure = null;
  assert.deepEqual(messages(await scan.sinceLastScan([])), ["ERROR unseen"]);
});

await test("the first scan starts after a full read, so an earlier scenario's undelivered line is not charged to it", async () => {
  const consoles = new FakeConsoles();
  consoles.undelivered = ["ERROR of the scenario before"];
  const scan = await scanOf(consoles);
  await scan.start();
  assert.equal(consoles.reads, 1);
  assert.deepEqual(await scan.settledSinceLastScan([]), []);
});
