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
