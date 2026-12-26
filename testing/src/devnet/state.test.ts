import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { type TestContext } from "node:test";
import { removePath } from "../lib/util";
import { newDevState, readDevState } from "./state";

function stateFile(t: TestContext, content: string | null): string {
  const directory = mkdtempSync(join(tmpdir(), "modl-devnet-"));
  t.after(() => {
    removePath(directory);
  });
  const file = join(directory, "state.json");
  if (content !== null) writeFileSync(file, content);
  return file;
}

await test("a network without a state file was never booted", (t) => {
  assert.equal(readDevState(stateFile(t, null)), null);
});

await test("a valid state file is read back", (t) => {
  const state = newDevState();
  assert.deepEqual(readDevState(stateFile(t, JSON.stringify(state))), state);
});

await test("a state file that cannot be read is an error, never a new network", (t) => {
  const broken = stateFile(t, '{"createdAt":');
  assert.throws(() => readDevState(broken), (error: unknown) => error instanceof Error && error.message.includes(broken) && error.message.includes("reset --yes"));
  const { seeded, ...unseeded } = newDevState();
  assert.deepEqual(seeded, []);
  assert.throws(() => readDevState(stateFile(t, JSON.stringify(unseeded))), /seeded/);
  assert.throws(() => readDevState(stateFile(t, "null")), /cannot be read/);
});
