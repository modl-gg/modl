import assert from "node:assert/strict";
import { chmodSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { type TestContext } from "node:test";
import { cancellable, CancelledError } from "../cancellation";
import { runOneShot, type OneShotRun } from "./docker";
import { ProcessTimeoutError } from "../process";
import { readTextFile, removePath, sleep } from "../util";

const RUN: OneShotRun = { image: "example:1", user: "1000:1000", workdir: "/", volumes: [], command: ["true"], timeoutMs: 1_000 };

function dockerThat(t: TestContext, run: string): () => string[] {
  const directory = mkdtempSync(join(tmpdir(), "modl-docker-"));
  const calls = join(directory, "calls");
  const docker = join(directory, "docker");
  writeFileSync(docker, `#!/bin/sh\nprintf '%s\\n' "$*" >> '${calls}'\nif [ "$1" = run ]; then\n  ${run}\nfi\n`);
  chmodSync(docker, 0o755);
  const path = process.env["PATH"] ?? "";
  process.env["PATH"] = `${directory}:${path}`;
  t.after(() => {
    process.env["PATH"] = path;
    removePath(directory);
  });
  return () => (readTextFile(calls) ?? "").split("\n").filter((line) => line !== "");
}

function containerOf(calls: readonly string[]): string {
  const name = /--name (\S+)/.exec(calls[0] ?? "")?.[1];
  if (name === undefined) throw new Error(`docker run named no container: ${calls.join(" / ")}`);
  return name;
}

await test("a container that does not end in time is removed and is an error, whatever its exit code may mean", async (t) => {
  for (const allowFailure of [false, true]) {
    const calls = dockerThat(t, "exec sleep 30");
    await assert.rejects(runOneShot({ ...RUN, timeoutMs: 2_000, allowFailure }), ProcessTimeoutError);
    assert.deepEqual(calls().slice(1), [`rm -f ${containerOf(calls())}`]);
  }
});

await test("a cancelled run removes its container", { timeout: 30_000 }, async (t) => {
  const calls = dockerThat(t, "exec sleep 30");
  const interruption = new AbortController();
  const run = cancellable(interruption.signal, async () => runOneShot({ ...RUN, timeoutMs: 30_000 }));
  const cancelled = assert.rejects(run, CancelledError);
  while (calls().length === 0) await sleep(20);
  interruption.abort(new CancelledError("stop"));
  await cancelled;
  assert.deepEqual(calls().slice(1), [`rm -f ${containerOf(calls())}`]);
});

await test("a non-zero exit is a result when the caller allows it", async (t) => {
  const calls = dockerThat(t, "echo refused; exit 3");
  const result = await runOneShot({ ...RUN, allowFailure: true });
  assert.equal(result.code, 3);
  assert.equal(result.stdout, "refused\n");
  assert.equal(calls().length, 1);
  await assert.rejects(runOneShot(RUN), /exited 3: refused/);
});
