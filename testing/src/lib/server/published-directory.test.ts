import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test, { type TestContext } from "node:test";
import { isPublished, publishOnce } from "./published-directory";
import { removePath } from "../util";

function parentDirectory(t: TestContext): string {
  const directory = mkdtempSync(join(tmpdir(), "modl-published-"));
  t.after(() => {
    removePath(directory);
  });
  return directory;
}

async function buildWith(staging: string, content: string): Promise<void> {
  writeFileSync(join(staging, "server.jar"), content);
  return Promise.resolve();
}

await test("a target that exists without the marker is replaced", async (t) => {
  const parent = parentDirectory(t);
  for (const [name, leftover] of [["empty", null], ["partial", "stale.jar"]] as const) {
    const target = join(parent, name);
    mkdirSync(target);
    if (leftover !== null) writeFileSync(join(target, leftover), "old");
    await publishOnce(target, async (staging) => buildWith(staging, name));
    assert.ok(isPublished(target), name);
    assert.deepEqual(readdirSync(target).sort(), [".published", "server.jar"], name);
    assert.equal(readFileSync(join(target, "server.jar"), "utf8"), name);
  }
});

await test("a published target is kept, also when it appears during the build", async (t) => {
  const target = join(parentDirectory(t), "install");
  await publishOnce(target, async (staging) => {
    await publishOnce(target, async (other) => buildWith(other, "first"));
    await buildWith(staging, "second");
  });
  await publishOnce(target, async () => Promise.reject(new Error("built again")));
  assert.equal(readFileSync(join(target, "server.jar"), "utf8"), "first");
});

await test("a failing build leaves nothing behind", async (t) => {
  const parent = parentDirectory(t);
  await assert.rejects(publishOnce(join(parent, "install"), async () => Promise.reject(new Error("no download"))), /no download/);
  assert.deepEqual(readdirSync(parent), []);
});
