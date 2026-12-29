import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { REPO_ROOT } from "../lib/paths";
import { SETTINGS_EDITS, SETTINGS_WITHOUT_AN_EDIT } from "./flows/flows-settings";
import { SETTINGS_PAGES } from "./screens";

const SETTINGS_ACCESS = join(REPO_ROOT, "panel", "client", "src", "features", "settings", "settings-access.ts");
const PAGE_LIST = /SETTINGS_PAGE_IDS = \[([^\]]*)\] as const/;
const PAGE_ID = /'([^']+)'/g;

function panelSettingsPages(): string[] {
  const list = PAGE_LIST.exec(readFileSync(SETTINGS_ACCESS, "utf8"))?.[1] ?? "";
  return [...list.matchAll(PAGE_ID)].map((match) => match[1] ?? "");
}

await test("every settings page of the panel has a screenshot", () => {
  const pages = panelSettingsPages();
  assert.ok(pages.length > 0, `no settings pages found in ${SETTINGS_ACCESS}`);
  assert.deepEqual([...SETTINGS_PAGES].sort(), pages.sort());
});

await test("every settings page is edited by a flow or names why not, never both", () => {
  const edited = [...new Set(SETTINGS_EDITS.map((edit) => edit.page))];
  assert.deepEqual([...edited, ...Object.keys(SETTINGS_WITHOUT_AN_EDIT)].sort(), [...SETTINGS_PAGES].sort());
});
