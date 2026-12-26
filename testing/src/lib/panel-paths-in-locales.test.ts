import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { basename, join } from "node:path";
import test from "node:test";
import { parse } from "yaml";
import { z } from "zod";
import { localeLookup } from "./panel-locale";
import { REPO_ROOT } from "./paths";

const CORE_LOCALES = join(REPO_ROOT, "minecraft", "core", "src", "main", "resources", "gg", "modl", "minecraft", "core", "locale");
const PANEL_LOCALES = join(REPO_ROOT, "panel", "client", "src", "locales");
const LANGUAGE_COUNT = 11;

const NAMED_PATHS = z.object({
  panel_account: z.object({ link_invalid_code: z.string(), login_not_linked: z.string() }),
  server_features: z.object({ command: z.object({ proxycmd: z.object({ disabled: z.string() }) }) }),
});

function panelLanguage(coreLocale: string): string {
  return coreLocale.slice(0, coreLocale.indexOf("_"));
}

function settingsPath(language: string, group: string, page: string): string {
  const text = localeLookup(language);
  return ["common.settings", `settings.groups.${group}`, `settings.pages.${page}`].map((key) => text(key)).join(" > ");
}

const coreLocales = readdirSync(CORE_LOCALES).filter((file) => file.endsWith(".yml")).map((file) => basename(file, ".yml"));

await test("the plugin and the panel have the same languages", () => {
  const panelLanguages = readdirSync(PANEL_LOCALES).filter((file) => file.endsWith(".json")).map((file) => basename(file, ".json"));
  assert.equal(coreLocales.length, LANGUAGE_COUNT);
  assert.deepEqual(coreLocales.map(panelLanguage).sort(), panelLanguages.sort());
});

for (const locale of coreLocales) {
  await test(`${locale} names panel pages by the labels the panel shows in that language`, () => {
    const document: unknown = parse(readFileSync(join(CORE_LOCALES, `${locale}.yml`), "utf8"));
    const texts = NAMED_PATHS.parse(document);
    const profile = settingsPath(panelLanguage(locale), "account", "profile");
    const servers = settingsPath(panelLanguage(locale), "general", "minecraftServers");
    for (const [text, path] of [
      [texts.panel_account.link_invalid_code, profile],
      [texts.panel_account.login_not_linked, profile],
      [texts.server_features.command.proxycmd.disabled, servers],
    ] as const) {
      assert.ok(text.includes(path), `"${text}" does not name ${path}`);
    }
  });
}
