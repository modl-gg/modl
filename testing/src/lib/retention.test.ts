import assert from "node:assert/strict";
import { existsSync, mkdirSync, mkdtempSync, utimesSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { REPORT_RETENTION_MS, removeOlderThan } from "./retention";
import { removePath } from "./util";

const NOW = Date.UTC(2026, 11, 26);

await test("reports older than the retention are removed, newer ones and a missing folder are left alone", (t) => {
  const directory = mkdtempSync(join(tmpdir(), "modl-retention-"));
  t.after(() => {
    removePath(directory);
  });
  const old = join(directory, "old");
  const oldFile = join(directory, "old.log");
  const recent = join(directory, "recent");
  for (const folder of [old, recent]) {
    mkdirSync(folder);
    writeFileSync(join(folder, "summary.md"), "report");
  }
  writeFileSync(oldFile, "log");
  const expired = (NOW - REPORT_RETENTION_MS) / 1000 - 1;
  const kept = (NOW - REPORT_RETENTION_MS) / 1000 + 1;
  utimesSync(old, expired, expired);
  utimesSync(oldFile, expired, expired);
  utimesSync(recent, kept, kept);

  removeOlderThan(directory, REPORT_RETENTION_MS, NOW);
  removeOlderThan(join(directory, "missing"), REPORT_RETENTION_MS, NOW);

  assert.equal(existsSync(old), false);
  assert.equal(existsSync(oldFile), false);
  assert.equal(existsSync(join(recent, "summary.md")), true);
});
