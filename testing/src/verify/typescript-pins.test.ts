import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { z } from "zod";
import { HARNESS_ROOT, REPO_ROOT } from "../lib/paths";

const COMPILER = "@typescript/native";
const COMPILER_PATH = `node_modules/${COMPILER}`;
const MANIFEST = z.object({ scripts: z.record(z.string(), z.string()), devDependencies: z.record(z.string(), z.string()) });
const LOCK = z.object({ packages: z.record(z.string(), z.object({ version: z.string().optional() })) });

function json(...path: string[]): unknown {
  return JSON.parse(readFileSync(join(...path), "utf8"));
}

const PANEL = MANIFEST.parse(json(REPO_ROOT, "panel", "package.json"));

await test("the panel and the harness check their types with the same TypeScript 7", () => {
  assert.match(PANEL.devDependencies[COMPILER] ?? "", /^npm:typescript@7\.\d+\.\d+$/);
  assert.equal(MANIFEST.parse(json(HARNESS_ROOT, "package.json")).devDependencies[COMPILER], PANEL.devDependencies[COMPILER]);
});

await test("the panel's type check runs the installed TypeScript 7, not the first tsc on the PATH", () => {
  const steps = (PANEL.scripts["typecheck"] ?? "").split(" && ");
  assert.equal(steps.length, 2);
  for (const step of steps) assert.ok(step.startsWith(`node ${COMPILER_PATH}/bin/tsc --noEmit`), step);
  const installed = LOCK.parse(json(REPO_ROOT, "package-lock.json")).packages[`panel/${COMPILER_PATH}`]?.version;
  assert.equal(`npm:typescript@${installed ?? "missing"}`, PANEL.devDependencies[COMPILER]);
});
