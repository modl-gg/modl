import { readFileSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";
import { jsonField } from "./http";
import { REPO_ROOT } from "../paths";

const LOCALES_DIR = join(REPO_ROOT, "panel", "client", "src", "locales");
const LOCALE = z.record(z.string(), z.unknown());

export type LocaleText = (key: string, values?: Readonly<Record<string, string>>) => string;

export function localeLookup(language = "en"): LocaleText {
  const root: unknown = LOCALE.parse(JSON.parse(readFileSync(join(LOCALES_DIR, `${language}.json`), "utf8")));
  return (key, values = {}) => {
    let current: unknown = root;
    for (const part of key.split(".")) current = jsonField(current, part);
    if (typeof current !== "string") throw new Error(`the ${language} panel locale has no string ${key}`);
    return current.replace(/\{\{(\w+)\}\}/g, (placeholder, name: string) => values[name] ?? placeholder);
  };
}
