import assert from "node:assert/strict";
import test from "node:test";
import { createLogger } from "../lib/log";
import type { UpOptions } from "../lib/environment/state";
import { UP_REQUEST_FIELDS, upOptions } from "../lib/environment/up-request";
import { sameEnvironment, suiteAutoUp } from "./index";

const logger = createLogger("auto-up-test");

const RUNNING: UpOptions = {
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
};

const OTHER_OPTIONS: Omit<UpOptions, "fresh"> = {
  topology: "remote",
  presetAdminEmail: "owner@modl.test",
  remoteBackend: "compose",
  proxyPacketEvents: false,
  line: "1.21",
  java: 27,
  fabricLoader: "0.20.1",
  deferSetup: true,
  updateFixture: true,
  realClient: true,
  voice: "svc",
};

await test("scenarios without a topology to boot refuse every up field that is set", async () => {
  await assert.rejects(suiteAutoUp(undefined, UP_REQUEST_FIELDS.parse({ fresh: true, deferSetup: true }), logger), /^Error: the up fields fresh, deferSetup need a topology to boot/);
  await assert.rejects(suiteAutoUp(undefined, UP_REQUEST_FIELDS.parse({ proxyPacketEvents: false }), logger), /^Error: the up fields proxyPacketEvents need a topology to boot/);
});

await test("scenarios without a topology and without up fields run against the running topology", async () => {
  assert.equal(await suiteAutoUp(undefined, UP_REQUEST_FIELDS.parse({}), logger), null);
});

await test("a running environment is reused for the same options, however it was started", () => {
  assert.ok(sameEnvironment({ ...RUNNING, fresh: true }, RUNNING));
});

await test("a difference in any option boots a new environment", () => {
  for (const [option, value] of Object.entries(OTHER_OPTIONS)) {
    assert.ok(!sameEnvironment(RUNNING, { ...RUNNING, [option]: value }), option);
  }
});

await test("up options are the same after they were stored as JSON", () => {
  const options = upOptions({ topology: "standalone" });
  const stored: unknown = JSON.parse(JSON.stringify(options));
  assert.deepEqual(stored, options);
});
