import assert from "node:assert/strict";
import { spawn, type ChildProcessByStdio } from "node:child_process";
import type { Readable } from "node:stream";
import { setTimeout as delay } from "node:timers/promises";
import { text } from "node:stream/consumers";
import test from "node:test";
import { pathToFileURL } from "node:url";
import { join } from "node:path";
import { HARNESS_ROOT } from "./paths";

const OUTPUT_BYTES = 1_000_000;
const EXIT_CODE = 3;
const SCRIPT = `
  import { exitAfterOutput } from ${JSON.stringify(pathToFileURL(join(HARNESS_ROOT, "src", "lib", "cli-args.ts")).href)};
  process.stdout.write("x".repeat(${String(OUTPUT_BYTES)}));
  await exitAfterOutput(${String(EXIT_CODE)});
`;

function printingChild(): ChildProcessByStdio<null, Readable, Readable> {
  return spawn(process.execPath, ["--import", "tsx", "--input-type=module", "-e", SCRIPT], { cwd: HARNESS_ROOT, stdio: ["ignore", "pipe", "pipe"] });
}

async function exitCode(child: ChildProcessByStdio<null, Readable, Readable>): Promise<number | null> {
  return new Promise((resolve, reject) => {
    child.once("error", reject);
    child.once("close", resolve);
  });
}

await test("a slow reader gets the whole output before the process ends", async () => {
  const child = printingChild();
  const ended = exitCode(child);
  const errors = text(child.stderr);
  let bytes = 0;
  for await (const chunk of child.stdout) {
    if (chunk instanceof Uint8Array) bytes += chunk.byteLength;
    await delay(5);
  }
  assert.equal(await errors, "");
  assert.equal(await ended, EXIT_CODE);
  assert.equal(bytes, OUTPUT_BYTES);
});

await test("a reader that closes early ends the process with its own exit code and no stack trace", async () => {
  const child = printingChild();
  const ended = exitCode(child);
  const errors = text(child.stderr);
  child.stdout.destroy();
  assert.equal(await errors, "");
  assert.equal(await ended, EXIT_CODE);
});
