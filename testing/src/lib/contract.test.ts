import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { ConsolePatterns } from "./contract";
import { REPO_ROOT } from "./paths";

const CORE_LOCALE = join(REPO_ROOT, "minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/en_US.yml");
const RELOAD_SUCCESS = /^\s*reload_success:\s*"([^"]*)"\s*$/m;
const COLOR_CODE = /&[0-9a-fk-or]/g;

await test("the /modl reload completion pattern is the en_US reload_success message", () => {
  const value = RELOAD_SUCCESS.exec(readFileSync(CORE_LOCALE, "utf8"))?.[1];
  assert.ok(value !== undefined, `${CORE_LOCALE} has no reload_success message`);
  const message = value.replace(COLOR_CODE, "");
  assert.equal(ConsolePatterns.modlReloadComplete.exec(message)?.[0], message);
});

await test("every stat wipe the plugin gives up on is a stat wipe that was not done", () => {
  const lines = [
    "[stat-wipe] Failed for Steve; it stays pending without keeping the player out",
    "[stat-wipe] Failed to acknowledge for PUN-1: timeout",
    "[stat-wipe] Skipped a stat wipe with an invalid player id",
    "[stat-wipe] Ignored a stat wipe for an invalid player id from the modl network",
  ];
  for (const line of lines) {
    assert.match(line, ConsolePatterns.statWipeNotDone);
  }
});
