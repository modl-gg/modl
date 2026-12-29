import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { patchYamlFile, YamlSnapshot } from "./config-files";
import { removePath } from "../util";

const ORIGINAL = ["# keep this line", "command_sources:", "  command_blocks: false # off by default", "locale: en_US", ""].join("\n");
const KEYS = ["command_sources.command_blocks", "command_sources.execute_as", "database.url"];

await test("a snapshot puts changed keys back, removes added ones, and leaves the rest of the file alone", (t) => {
  const directory = mkdtempSync(join(tmpdir(), "modl-yaml-"));
  t.after(() => {
    removePath(directory);
  });
  const file = join(directory, "config.yml");
  writeFileSync(file, ORIGINAL);
  const snapshot = new YamlSnapshot(file, KEYS);

  patchYamlFile(file, { "command_sources.command_blocks": true, "command_sources.execute_as": true, locale: "de_DE" });
  assert.notEqual(readFileSync(file, "utf8"), ORIGINAL);
  snapshot.restore();

  assert.equal(readFileSync(file, "utf8"), ORIGINAL.replace("en_US", "de_DE"));
});
