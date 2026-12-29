import assert from "node:assert/strict";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { after } from "node:test";
import { z } from "zod";
import { KEPT_SAMPLES, ScenarioTimings, type TimingPlace } from "./scenario-timings";
import { readExistingJson, removePath, writeJson } from "../lib/util";

const directory = mkdtempSync(join(tmpdir(), "modl-timings-"));
after(() => {
  removePath(directory);
});

const STANDALONE: TimingPlace = { topology: "standalone", line: "latest", variant: null };
const NETWORK: TimingPlace = { topology: "network", line: "latest", variant: null };

function timingsOf(content: unknown): ScenarioTimings {
  const file = join(directory, "timings.json");
  writeJson(file, content);
  return ScenarioTimings.load(file);
}

await test("one busy run changes no estimate, and a faster run counts at once", () => {
  const timings = timingsOf({});
  timings.recordScenario("smoke", STANDALONE, 40);
  timings.recordScenario("smoke", STANDALONE, 200);
  assert.equal(timings.scenarioSeconds("smoke", STANDALONE), 40);
  timings.recordScenario("smoke", STANDALONE, 25);
  assert.equal(timings.scenarioSeconds("smoke", STANDALONE), 25);
});

await test("a scenario that became slower shows once every faster run left the window", () => {
  const timings = timingsOf({});
  timings.recordBoot(STANDALONE, 30);
  for (let run = 1; run < KEPT_SAMPLES; run += 1) timings.recordBoot(STANDALONE, 60 + run);
  assert.equal(timings.bootSeconds(STANDALONE), 30);
  timings.recordBoot(STANDALONE, 70);
  assert.equal(timings.bootSeconds(STANDALONE), 61);
});

await test("a file with single numbers is read as one run each, and saving keeps the newest runs", () => {
  const timings = timingsOf({ "smoke|standalone|latest": 40, "gui|standalone|latest": [3, 2] });
  assert.equal(timings.scenarioSeconds("smoke", STANDALONE), 40);
  assert.equal(timings.scenarioSeconds("gui", STANDALONE), 2);
  for (let run = 0; run < KEPT_SAMPLES; run += 1) timings.recordScenario("smoke", STANDALONE, 50 + run);
  const file = join(directory, "saved.json");
  timings.save(file);
  assert.deepEqual(readExistingJson(file, z.unknown()), { "gui|standalone|latest": [3, 2], "smoke|standalone|latest": [50, 51, 52, 53, 54] });
});

await test("a place without its own runs borrows the average of the lowest ones", () => {
  const timings = timingsOf({ "smoke|standalone|latest": [900, 20], "smoke|standalone|folia": [40, 800] });
  assert.equal(timings.scenarioSeconds("smoke", { ...STANDALONE, line: "1.21" }), 30);
  assert.equal(timings.scenarioSeconds("smoke", NETWORK), 30);
});

await test("a missing or broken file leaves the default estimates", () => {
  assert.equal(ScenarioTimings.load(join(directory, "none.json")).scenarioSeconds("smoke", STANDALONE), 45);
  assert.equal(timingsOf({ "smoke|standalone|latest": [] }).bootSeconds(STANDALONE), 90);
});
