import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { REPO_ROOT } from "../paths";

const API_PAGE = join(REPO_ROOT, "wiki", "API.md");
const BACKEND = join(REPO_ROOT, "backend", "src", "main", "java", "gg", "modl", "backend");
const TOGGLE_OPTION = /^ {4}([A-Z][A-Z_]*)\(PunishmentData\./gm;
const UNAVAILABLE_CODE = /^ {8}[A-Z][A-Z_]*\("(DATABASE_[A-Z_]+)"/gm;
const BUSY_CODE = /DATABASE_BUSY_CODE = "([A-Z_]+)"/g;

const page = readFileSync(API_PAGE, "utf8");

function namesInSource(pattern: RegExp, ...path: string[]): string[] {
  const names = [...readFileSync(join(BACKEND, ...path), "utf8").matchAll(pattern)].map((match) => match[1] ?? "");
  assert.ok(names.length > 0, `${path.join("/")} has nothing that matches ${String(pattern)}`);
  return [...new Set(names)];
}

function missingFromPage(names: readonly string[]): string[] {
  return names.filter((name) => !page.includes(`\`${name}\``));
}

await test("the API page names every option a punishment can be toggled by", () => {
  assert.deepEqual(missingFromPage(namesInSource(TOGGLE_OPTION, "punishment", "data", "PunishmentToggleOption.java")), []);
});

await test("the API page names every code of a busy or unavailable database", () => {
  const codes = [
    ...namesInSource(UNAVAILABLE_CODE, "database", "failure", "DatabaseUnavailableException.java"),
    ...namesInSource(BUSY_CODE, "infrastructure", "exception", "GlobalExceptionHandler.java"),
  ];
  assert.deepEqual(missingFromPage(codes), []);
});
