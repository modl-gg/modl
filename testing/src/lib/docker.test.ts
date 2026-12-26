import assert from "node:assert/strict";
import test from "node:test";
import { containerExit, unreclaimableMemoryMb, type ContainerState } from "./docker";

const MEGABYTE = 1024 * 1024;

function state(overrides: Partial<ContainerState>): ContainerState {
  return { exists: true, status: "running", exitCode: 0, startedAt: null, oomKilled: false, ...overrides };
}

await test("only a container that ended has an exit, which names its code and an OOM kill", () => {
  assert.equal(containerExit(state({ status: "running" })), null);
  assert.equal(containerExit(state({ exists: false, status: "missing", exitCode: null })), null);
  assert.equal(containerExit(state({ status: "created" })), null);
  assert.equal(containerExit(state({ status: "exited", exitCode: 1 })), "exited (code 1)");
  assert.equal(containerExit(state({ status: "dead", exitCode: 137, oomKilled: true })), "exited (code 137, OOM killed)");
});

await test("the memory a container cannot give back is its anonymous and shared memory, without the page cache", () => {
  const stat = `anon ${String(1800 * MEGABYTE)}\nfile ${String(900 * MEGABYTE)}\nkernel 4096\nshmem ${String(12 * MEGABYTE)}\nanon_thp ${String(600 * MEGABYTE)}\n`;
  assert.equal(unreclaimableMemoryMb(stat), 1812);
});

await test("a memory report without both figures is no measurement", () => {
  assert.equal(unreclaimableMemoryMb(""), null);
  assert.equal(unreclaimableMemoryMb("anon 4096\n"), null);
  assert.equal(unreclaimableMemoryMb("cache 4096\nrss 4096\n"), null);
});
