import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import type { Logger } from "../lib/log";
import { removePath, writeText } from "../lib/util";
import { FileDigests, fingerprintOf, isRunInput, RunInputs } from "./run-inputs";

function warningsInto(warnings: string[]): Logger {
  return { debug: () => undefined, info: () => undefined, warn: (message) => warnings.push(message), error: () => undefined };
}

await test("documentation and unit tests are no inputs, everything else is", () => {
  for (const path of ["README.md", "wiki/images/a.png", "listings/images/a.gif", "testing/src/lib/util.test.ts"]) assert.equal(isRunInput(path), false, path);
  for (const path of ["testing/src/lib/util.ts", "testing/fixtures/litebans/build.gradle.kts", "backend/src/main/resources/application.properties", "Dockerfile"]) assert.equal(isRunInput(path), true, path);
});

await test("the fingerprint follows every byte, every name, and every setting, and reads a missing file as missing", async () => {
  const directory = mkdtempSync(join(tmpdir(), "modl-inputs-"));
  try {
    const jar = join(directory, "modl.jar");
    const missing = join(directory, "missing.jar");
    writeText(jar, "one");
    const first = await fingerprintOf([jar, missing], "settings");
    assert.equal(await fingerprintOf([jar, missing], "settings"), first);
    assert.notEqual(await fingerprintOf([jar, missing], "other settings"), first);
    assert.notEqual(await fingerprintOf([jar], "settings"), first);
    mkdirSync(join(directory, "folder"));
    assert.equal((await fingerprintOf([join(directory, "folder")], "settings")).length, 64);
    writeText(jar, "two");
    assert.notEqual(await fingerprintOf([jar, missing], "settings"), first);
    writeText(jar, "one");
    writeText(missing, "");
    assert.notEqual(await fingerprintOf([jar, missing], "settings"), first);
  } finally {
    removePath(directory);
  }
});

await test("a second look at the same files sees a changed, a removed, and a new file", async () => {
  const directory = mkdtempSync(join(tmpdir(), "modl-inputs-"));
  try {
    const digests = new FileDigests();
    const jar = join(directory, "modl.jar");
    writeText(jar, "one");
    const first = await fingerprintOf([jar], "settings", digests);
    assert.equal(await fingerprintOf([jar], "settings", digests), first);
    writeText(jar, "three");
    assert.notEqual(await fingerprintOf([jar], "settings", digests), first);
    removePath(jar);
    const removed = await fingerprintOf([jar], "settings", digests);
    assert.notEqual(removed, first);
    writeText(jar, "one");
    assert.equal(await fingerprintOf([jar], "settings", digests), first);
  } finally {
    removePath(directory);
  }
});

await test("once the inputs differ, no later job counts, even when they change back, and the reason is said once", async () => {
  const warnings: string[] = [];
  const readings = ["a", "a", "b", "a"];
  const inputs = await RunInputs.capture(warningsInto(warnings), async () => Promise.resolve(readings.shift() ?? "a"));
  assert.equal(inputs.fingerprint, "a");
  assert.equal(await inputs.unchanged(), true);
  assert.equal(await inputs.unchanged(), false);
  assert.equal(await inputs.unchanged(), false);
  assert.equal(warnings.length, 1);
  assert.match(warnings[0] ?? "", /changed while the matrix ran/);
});

await test("inputs that cannot be read stop nothing, are said once, and prove nothing", async () => {
  const warnings: string[] = [];
  const unreadable = async () => Promise.reject<string>(new Error("git is missing"));
  const inputs = await RunInputs.capture(warningsInto(warnings), unreadable);
  assert.equal(inputs.fingerprint, null);
  assert.equal(await inputs.unchanged(), false);
  assert.equal(warnings.length, 1);
  assert.match(warnings[0] ?? "", /git is missing/);
});
