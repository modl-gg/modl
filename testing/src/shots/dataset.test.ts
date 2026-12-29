import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { SOURCE_DIR } from "../lib/paths";
import { DATASET_NEUTRAL_SOURCES, DATASET_SOURCES } from "./dataset";

const DATASET_WRITERS = ["seed/dataset.ts", "shots/automod.ts"];
const LIB_IMPORT = /^import (?!type )[^;]*? from "\.\.\/(lib\/[^"]+)";$/gm;

function libImports(source: string): string[] {
  return [...source.matchAll(LIB_IMPORT)].map((match) => `${match[1] ?? ""}.ts`);
}

await test("imports that carry values are found, type imports are not", () => {
  const source = [
    'import { a } from "../lib/one";',
    'import type { B } from "../lib/two";',
    "import {",
    "  c,",
    "  type D,",
    '} from "../lib/three";',
    'import { e } from "./near";',
  ].join("\n");
  assert.deepEqual(libImports(source), ["lib/one.ts", "lib/three.ts"]);
});

await test("the dataset key covers every library file the dataset is written with", () => {
  const imported = DATASET_WRITERS.flatMap((file) => libImports(readFileSync(join(SOURCE_DIR, file), "utf8")));
  assert.ok(imported.includes("lib/panel/minecraft-api.ts"));
  assert.deepEqual(imported.filter((file) => !DATASET_SOURCES.includes(file) && !Object.hasOwn(DATASET_NEUTRAL_SOURCES, file)), []);
});

await test("every source of the dataset key exists and is listed once", () => {
  const listed = [...DATASET_SOURCES, ...Object.keys(DATASET_NEUTRAL_SOURCES)];
  assert.equal(new Set(listed).size, listed.length);
  assert.deepEqual(listed.filter((file) => !existsSync(join(SOURCE_DIR, file))), []);
});
