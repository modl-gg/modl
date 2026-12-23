import assert from "node:assert/strict";
import test from "node:test";
import { createLogger } from "../lib/log";
import { upRequestOf } from "../lib/up-request";
import { suiteAutoUp } from "./index";

const logger = createLogger("auto-up-test");

await test("scenarios without a topology to boot refuse every up field that is set", async () => {
  await assert.rejects(suiteAutoUp(undefined, upRequestOf({ fresh: true, deferSetup: true }), logger), /^Error: the up fields fresh, deferSetup need a topology to boot/);
  await assert.rejects(suiteAutoUp(undefined, upRequestOf({ proxyPacketEvents: false }), logger), /^Error: the up fields proxyPacketEvents need a topology to boot/);
});

await test("scenarios without a topology and without up fields run against the running topology", async () => {
  assert.equal(await suiteAutoUp(undefined, upRequestOf({}), logger), null);
});
