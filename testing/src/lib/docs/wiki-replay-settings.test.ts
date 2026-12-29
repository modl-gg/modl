import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { getOption, type DescField } from "@bufbuild/protobuf";
import { field as validateRules } from "@proto/buf/validate/validate_pb";
import { ReplaySettingsSchema } from "@proto/modl/v1/replay_pb";
import { REPO_ROOT } from "../paths";

const REPLAYS_PAGE = join(REPO_ROOT, "wiki", "Replays.md");
const SETTINGS_HEADER = "| Setting | Default | Meaning |";
const RANGE = /\((\d+) to (\d+)(?: characters)?\)/;

interface Range {
  min: number;
  max: number;
}

const BOUNDED_SETTINGS: readonly (readonly [string, DescField])[] = [
  ["Name in reports", ReplaySettingsSchema.field.anticheatName],
  ["History window", ReplaySettingsSchema.field.windowSeconds],
  ["Radius", ReplaySettingsSchema.field.radiusBlocks],
  ["Memory per server", ReplaySettingsSchema.field.memoryBudgetMb],
];

function wireRange(field: DescField): Range {
  const rules = getOption(field, validateRules).type;
  if (rules.case === "string") return { min: Number(rules.value.minLen), max: Number(rules.value.maxLen) };
  assert.equal(rules.case, "uint32", `${field.name} has no uint32 or string rules`);
  const { greaterThan, lessThan } = rules.value;
  if (greaterThan.case !== "gte" || lessThan.case !== "lte") return assert.fail(`${field.name} has no inclusive range`);
  return { min: greaterThan.value, max: lessThan.value };
}

function settingMeanings(markdown: string): ReadonlyMap<string, string> {
  const lines = markdown.split("\n");
  const start = lines.indexOf(SETTINGS_HEADER);
  assert.notEqual(start, -1, `no table headed ${SETTINGS_HEADER}`);
  const meanings = new Map<string, string>();
  for (const line of lines.slice(start + 2)) {
    if (!line.startsWith("|")) break;
    const [setting = "", , meaning = ""] = line.slice(1, -1).split("|").map((cell) => cell.trim());
    meanings.set(setting, meaning);
  }
  return meanings;
}

function documentedRange(meaning: string): Range | null {
  const match = RANGE.exec(meaning);
  if (match?.[1] === undefined || match[2] === undefined) return null;
  return { min: Number(match[1]), max: Number(match[2]) };
}

void test("the replay settings table states the ranges the wire message enforces", () => {
  const meanings = settingMeanings(readFileSync(REPLAYS_PAGE, "utf8"));
  for (const [setting, field] of BOUNDED_SETTINGS) {
    const meaning = meanings.get(setting);
    assert.notEqual(meaning, undefined, `${REPLAYS_PAGE} has no row for ${setting}`);
    assert.deepEqual(documentedRange(meaning ?? ""), wireRange(field), `${setting} in ${REPLAYS_PAGE}`);
  }
});
