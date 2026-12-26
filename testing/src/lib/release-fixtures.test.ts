import assert from "node:assert/strict";
import { mkdtempSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { fixtureSources } from "./release-fixtures";
import { removePath, sourceDigest } from "./util";

await test("the test releases are rebuilt when the code that builds and signs them changes", () => {
  const sources = fixtureSources();
  for (const source of sources) assert.ok(statSync(source).size > 0, `${source} is empty`);
  for (const expected of ["release-fixtures.ts", "modl.release.gradle.kts", "WriteReleaseManifest.kt", "ReleaseManifestTool.java"]) {
    assert.ok(sources.some((source) => source.endsWith(`/${expected}`)), `${expected} is not an input`);
  }
});

await test("the source digest changes with a file's content and with its path", (t) => {
  const directory = mkdtempSync(join(tmpdir(), "modl-digest-"));
  t.after(() => {
    removePath(directory);
  });
  const first = join(directory, "first.txt");
  const second = join(directory, "second.txt");
  writeFileSync(first, "one");
  writeFileSync(second, "one");
  const digest = sourceDigest([first]);
  assert.equal(sourceDigest([first]), digest);
  assert.notEqual(sourceDigest([second]), digest);
  writeFileSync(first, "two");
  assert.notEqual(sourceDigest([first]), digest);
});
