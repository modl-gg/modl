import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { z } from "zod";
import { DEV_SERVERS } from "../../devnet/layout";
import { SCENARIOS } from "../../scenarios/index";
import { KNOWN_BREAKAGES_FILE } from "../../scenarios/framework/known-breakages";
import { VIDEOS } from "../../video/catalog";
import * as contract from "../contract/contract";
import { tableRows } from "./markdown-table";
import { HARNESS_ROOT } from "../paths";
import { memoryMegabytes } from "../topology/compose";

const README = readFileSync(join(HARNESS_ROOT, "README.md"), "utf8");
const SCENARIO_TABLE = "| Scenario | Topologies | Checks |";
const BREAKAGE_TABLE = "| Id | Where | Symptom |";
const VIDEO_TABLE = "| id | Wiki page | Topology |";
const NOT_RECORDED = "not recorded yet";
const NAME_IN_CODE = /`([\w-]+)`/g;
const SETUP_CODE_NAME = /`(SETUP_[A-Z_]+)`/g;
const BREAKAGES = z.array(z.object({ id: z.string(), scenarios: z.union([z.literal("all"), z.array(z.string())]) }));
const RECORDED_VIDEOS = z.object({ videos: z.array(z.object({ id: z.string() })) });
const DEV_SERVER_LABELS = { proxy: "proxy", botgate: "bot gate", latest: "latest", legacy: "legacy" } as const satisfies Record<keyof typeof DEV_SERVERS, string>;

function readJsonFile(path: string): unknown {
  return JSON.parse(readFileSync(path, "utf8"));
}

function namesIn(text: string, pattern: RegExp = NAME_IN_CODE): string[] {
  return [...text.matchAll(pattern)].map((match) => match[1] ?? "");
}

function firstColumn(header: string): string[] {
  return tableRows(README, header).flatMap(([names]) => namesIn(names ?? "")).sort();
}

function stringValues(value: unknown): string[] {
  if (typeof value === "string") return [value];
  return typeof value === "object" && value !== null ? Object.values(value).flatMap(stringValues) : [];
}

await test("the scenario table names every scenario once and nothing else", () => {
  assert.deepEqual(firstColumn(SCENARIO_TABLE), SCENARIOS.map((scenario) => scenario.name).sort());
});

await test("the known breakages table has every entry with the scenarios it covers", () => {
  const entries = BREAKAGES.parse(readJsonFile(KNOWN_BREAKAGES_FILE));
  assert.deepEqual(firstColumn(BREAKAGE_TABLE), entries.map((entry) => entry.id).sort());
  const places = new Map(tableRows(README, BREAKAGE_TABLE).map(([id, where]) => [namesIn(id ?? "")[0], where ?? ""]));
  for (const { id, scenarios } of entries) {
    const where = places.get(id) ?? "";
    if (scenarios === "all") assert.match(where, /every scenario/, id);
    else assert.deepEqual(scenarios.filter((scenario) => !where.includes(`\`${scenario}\``)), [], id);
  }
});

await test("the video table has every video, and the text names exactly the ones without a recording", () => {
  assert.deepEqual(firstColumn(VIDEO_TABLE), VIDEOS.map((video) => video.id).sort());
  const recorded = new Set(RECORDED_VIDEOS.parse(readJsonFile(join(HARNESS_ROOT, "src", "video", "manifest.json"))).videos.map((video) => video.id));
  const sentences = README.split(/\n|(?<=\.) /).filter((sentence) => sentence.includes(NOT_RECORDED));
  assert.deepEqual(sentences.flatMap((sentence) => namesIn(sentence)).sort(), VIDEOS.map((video) => video.id).filter((id) => !recorded.has(id)).sort());
});

await test("the dev network notes give the memory limit of every server", () => {
  const limits = README.split("\n").find((line) => line.includes("Memory limits: ")) ?? "";
  for (const server of Object.values(DEV_SERVERS)) {
    const figure = `${DEV_SERVER_LABELS[server.name]} ${String(memoryMegabytes(server.memory.limit))} MB`;
    assert.ok(limits.includes(figure), `the README does not say "${figure}"`);
  }
});

await test("every setup code the README names is one the harness checks", () => {
  const known = new Set(stringValues(contract));
  assert.deepEqual(namesIn(README, SETUP_CODE_NAME).filter((name) => !known.has(name)), []);
});
