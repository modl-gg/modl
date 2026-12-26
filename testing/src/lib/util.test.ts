import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, utimesSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { type TestContext } from "node:test";
import { z } from "zod";
import { newestModification, offlineUuid, readExistingJson, removePath } from "./util";

const SHAPE = z.object({ name: z.string() });

function temporaryDirectory(t: TestContext): string {
  const directory = mkdtempSync(join(tmpdir(), "modl-util-"));
  t.after(() => {
    removePath(directory);
  });
  return directory;
}

function writeAt(file: string, seconds: number): void {
  writeFileSync(file, "content");
  utimesSync(file, seconds, seconds);
}

await test("an offline uuid is the one an offline Minecraft server gives the name", () => {
  assert.equal(offlineUuid("Notch"), "b50ad385-829d-3141-a216-7e7d7539ba7f");
});

await test("an existing JSON file is read or its problem is named with the file", (t) => {
  const file = join(temporaryDirectory(t), "state.json");
  writeFileSync(file, '{"name":"modl"}');
  assert.deepEqual(readExistingJson(file, SHAPE), { name: "modl" });
  writeFileSync(file, '{"name":');
  assert.throws(() => readExistingJson(file, SHAPE), (error: Error) => error.message.startsWith(`${file} cannot be read: `));
  writeFileSync(file, '{"name":1}');
  assert.throws(() => readExistingJson(file, SHAPE), (error: Error) => error.message.startsWith(`${file} cannot be read: `) && error.message.includes("name"));
});

await test("the newest modification leaves out the files that do not count", (t) => {
  const directory = temporaryDirectory(t);
  mkdirSync(join(directory, "nested"));
  writeAt(join(directory, "page.ts"), 1_000);
  writeAt(join(directory, "nested", "page.test.ts"), 2_000);
  assert.equal(newestModification(directory), 2_000_000);
  assert.equal(newestModification(directory, (file) => !file.endsWith(".test.ts")), 1_000_000);
  assert.equal(newestModification(join(directory, "page.ts")), 1_000_000);
});
