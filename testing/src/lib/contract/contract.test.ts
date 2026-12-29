import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { parse } from "yaml";
import { z } from "zod";
import { ConsolePatterns, PARDON_SUCCESS } from "./contract";
import { REPO_ROOT } from "../paths";
import { normalizedSource } from "./product-sources";

const CORE_LOCALE = join(REPO_ROOT, "minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/en_US.yml");

const LOCALE_TEXTS = z.object({
  general: z.object({ reload_success: z.string() }),
  pardon: z.object({ success_id: z.string(), success_player: z.string() }),
});

const texts = LOCALE_TEXTS.parse(parse(readFileSync(CORE_LOCALE, "utf8")));

function shown(text: string, values: Readonly<Record<string, string>> = {}): string {
  return Object.entries(values).reduce((line, [name, value]) => line.replaceAll(`{${name}}`, value), normalizedSource(text));
}

await test("the /modl reload completion pattern is the en_US reload_success message", () => {
  const message = shown(texts.general.reload_success);
  assert.equal(ConsolePatterns.modlReloadComplete.exec(message)?.[0], message);
});

await test("the pardon pattern matches the whole en_US answer to a pardon by punishment and by player", () => {
  for (const message of [
    shown(texts.pardon.success_id, { id: "3F9K2A" }),
    shown(texts.pardon.success_player, { player: "Steve", count: "2", type: "mute" }),
  ]) {
    assert.equal(PARDON_SUCCESS.exec(message)?.[0], message);
  }
});

await test("a command name placeholder is read as the default name of the command", () => {
  assert.equal(normalizedSource('"&cUse &e/{command_modl} import " + "status"'), '"Use /modl import status"');
});
