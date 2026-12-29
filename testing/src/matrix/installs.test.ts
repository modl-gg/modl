import assert from "node:assert/strict";
import test from "node:test";
import { setImmediate } from "node:timers/promises";
import type { Logger } from "../lib/log";
import type { LineName } from "../lib/environment/state";
import { installServers } from "./installs";

function warningsInto(warnings: string[]): Logger {
  return { debug: () => undefined, info: () => undefined, warn: (message) => warnings.push(message), error: () => undefined };
}

await test("each server is installed once, however many jobs need it, and never more than the given number at once", async () => {
  const installed: LineName[] = [];
  const warnings: string[] = [];
  let running = 0;
  let most = 0;
  await installServers(["neoforge-26.4", "latest", "neoforge-26.4", "forge-1.20.1", "latest"], 2, async (line) => {
    running += 1;
    most = Math.max(most, running);
    await setImmediate();
    installed.push(line);
    running -= 1;
  }, warningsInto(warnings));
  assert.deepEqual(installed.sort(), ["forge-1.20.1", "latest", "neoforge-26.4"]);
  assert.equal(most, 2);
  assert.deepEqual(warnings, []);
});

await test("a failed install is logged with the installer's message and stops neither the other installs nor the jobs", async () => {
  const installed: LineName[] = [];
  const warnings: string[] = [];
  await installServers(["forge-1.20.1", "latest"], 1, async (line) => {
    await setImmediate();
    if (line === "forge-1.20.1") throw new Error("the installer could not reach Mojang");
    installed.push(line);
  }, warningsInto(warnings));
  assert.deepEqual(installed, ["latest"]);
  assert.deepEqual(warnings, ["could not install the forge-1.20.1 server before the first job, so its jobs try again: the installer could not reach Mojang"]);
});
