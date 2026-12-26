import assert from "node:assert/strict";
import test from "node:test";
import { requireBuiltFiles, type BuiltFileChecks } from "./built-files";
import { matrixJob } from "./matrix-fixtures";

function recording(checked: string[]): BuiltFileChecks {
  return {
    pluginJar: () => checked.push("plugin"),
    embeddedArchive: () => checked.push("embedded"),
    serverJar: () => checked.push("server"),
    modJar: (loader) => checked.push(loader),
    scenario: (name) => checked.push(name),
  };
}

await test("each file the planned jobs need is checked once, and no other", () => {
  const checked: string[] = [];
  requireBuiltFiles([
    matrixJob({ scenarios: ["smoke", "gui"] }),
    matrixJob({ line: "forge-1.20.1", scenarios: ["smoke"] }),
    matrixJob({ line: "forge-1.20.1", topology: "remote", needsServerJar: true, scenarios: ["smoke"] }),
  ], recording(checked));
  assert.deepEqual(checked, ["plugin", "embedded", "server", "forge", "smoke", "gui"]);
});

await test("a run without a job needs no file", () => {
  const checked: string[] = [];
  requireBuiltFiles([], recording(checked));
  assert.deepEqual(checked, []);
});

await test("every missing file is named in one error", () => {
  const missing = (name: string) => () => {
    throw new Error(`${name} is missing`);
  };
  const checks: BuiltFileChecks = { ...recording([]), pluginJar: missing("the plugin"), scenario: missing("the fixture") };
  assert.throws(() => requireBuiltFiles([matrixJob()], checks), /^Error: the matrix cannot start:\n- the plugin is missing\n- the fixture is missing$/);
});
