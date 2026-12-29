import assert from "node:assert/strict";
import test from "node:test";
import { createLogger } from "../log";
import { resolvedUpOptions, UP_REQUEST_FIELDS, upOptions } from "./up-request";

const logger = createLogger("up-request-test");

await test("an up request keeps only its own fields", () => {
  assert.deepEqual(UP_REQUEST_FIELDS.parse({ names: ["smoke"], up: "standalone", down: true, retryFailed: true, line: "1.21", fresh: true }), { line: "1.21", fresh: true });
});

await test("an unknown line is refused at its own field", () => {
  const parsed = UP_REQUEST_FIELDS.safeParse({ line: "1.7" });
  assert.deepEqual(parsed.error?.issues.map((issue) => issue.path), [["line"]]);
});

await test("a request without fields gets the defaults", () => {
  assert.deepEqual(upOptions({ topology: "standalone" }), {
    topology: "standalone",
    fresh: false,
    presetAdminEmail: null,
    remoteBackend: "jar",
    proxyPacketEvents: true,
    line: "latest",
    java: null,
    fabricLoader: null,
    deferSetup: false,
    updateFixture: false,
    realClient: false,
    voice: "none",
  });
});

await test("a Java below the minimum of the line is refused", () => {
  assert.throws(() => upOptions({ topology: "standalone", line: "latest", java: "17" }), /on the latest line needs Java \d+ or newer, got --java 17$/);
});

await test("a Fabric Loader version on a Paper line is refused, the newest one before anything asks for it", async () => {
  const refusal = /^Error: --fabric-loader applies only to Fabric lines, not 1\.21$/;
  assert.throws(() => upOptions({ topology: "standalone", line: "1.21", fabricLoader: "0.20.1" }), refusal);
  await assert.rejects(resolvedUpOptions({ topology: "standalone", line: "1.21", fabricLoader: "newest" }, logger), refusal);
});
