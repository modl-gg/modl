import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { parseEnv } from "node:util";
import { HARNESS_ROOT } from "./paths";
import { checkEnvFile, parseSettings } from "./settings";

const DEFAULTS = parseSettings({});

await test("unset and blank settings take the defaults", () => {
  assert.deepEqual(DEFAULTS.embeddedHost, { limit: "3g", nonHeapMb: 1536 });
  assert.equal(DEFAULTS.bootTimeoutMs, 300_000);
  assert.equal(DEFAULTS.cpuBudget, null);
  assert.equal(DEFAULTS.pluginJarOverride, null);
  assert.equal(DEFAULTS.logLevel, "info");
  assert.deepEqual(parseSettings({ MODL_TEST_BOOT_TIMEOUT_MS: " ", MODL_TEST_CPUS: "", MODL_TEST_PLUGIN_JAR: "", MODL_TEST_LOG_LEVEL: "", MODL_TEST_OWNER_EMAIL: "" }), DEFAULTS);
});

await test("set values are read, and names the harness does not know are left to other tools", () => {
  const read = parseSettings({ MODL_TEST_CPUS: "2.5", MODL_TEST_PIDS_LIMIT: "700", MODL_TEST_LOG_LEVEL: "WARN", MODL_TEST_BOT_VERSION: " 1.21.4 ", MODL_TEST_LANE: "ci", PATH: "/bin" });
  assert.deepEqual(read, { ...DEFAULTS, cpuBudget: 2.5, pidsLimit: 700, logLevel: "warn", botVersionOverride: "1.21.4" });
});

await test("a value of the wrong kind is refused with its name, never replaced by the default", () => {
  assert.throws(() => parseSettings({ MODL_TEST_BOOT_TIMEOUT_MS: "5m" }), /^Error: MODL_TEST_BOOT_TIMEOUT_MS must be a positive whole number, not "5m"$/);
  assert.throws(() => parseSettings({ MODL_TEST_PIDS_LIMIT: "0" }), /^Error: MODL_TEST_PIDS_LIMIT must be a positive whole number, not "0"$/);
  assert.throws(() => parseSettings({ MODL_TEST_CPUS: "all" }), /^Error: MODL_TEST_CPUS must be a positive number, not "all"$/);
  assert.throws(() => parseSettings({ MODL_TEST_LOG_LEVEL: "verbose" }), /^Error: MODL_TEST_LOG_LEVEL must be one of debug, info, warn, error, not "verbose"$/);
});

await test("a name that would have no effect in .env is refused", () => {
  assert.throws(() => checkEnvFile("MODL_TEST_EMBEDDED_HEAP_MB=2304\n"), /^Error: unknown setting MODL_TEST_EMBEDDED_HEAP_MB in \.env \(valid: .*MODL_TEST_EMBEDDED_NON_HEAP_MB/);
  assert.throws(() => checkEnvFile("MODL_REPO_ROOT=/tmp/other\n"), /^Error: MODL_REPO_ROOT has no effect in \.env, set it in the shell$/);
  assert.throws(() => checkEnvFile("MODL_TEST_LANE=mine\n"), /^Error: MODL_TEST_LANE has no effect in \.env/);
  assert.doesNotThrow(() => checkEnvFile("MODL_TEST_CPUS=4\n"));
});

await test("the example file is accepted as it is", () => {
  const content = readFileSync(join(HARNESS_ROOT, ".env.example"), "utf8");
  checkEnvFile(content);
  assert.deepEqual(parseSettings(parseEnv(content)), DEFAULTS);
});
