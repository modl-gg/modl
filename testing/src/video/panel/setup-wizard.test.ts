import assert from "node:assert/strict";
import test from "node:test";
import { localeLookup } from "../../lib/panel/panel-locale";
import { connectedBadge, WIZARD_KEYS, WIZARD_TITLE_KEYS } from "./setup-wizard";

await test("every text the wizard looks for is a panel locale key", () => {
  const text = localeLookup();
  const missing = [...Object.values(WIZARD_TITLE_KEYS), ...Object.values(WIZARD_KEYS)].filter((key) => {
    try {
      return text(key).includes("{{");
    } catch {
      return true;
    }
  });
  assert.deepEqual(missing, []);
});

await test("the connected badge matches with and without its brackets", () => {
  const connected = localeLookup()(WIZARD_KEYS.serverConnected);
  assert.match(connected, connectedBadge());
  assert.match(`[${connected}]`, connectedBadge());
  assert.doesNotMatch(`Not ${connected}`, connectedBadge());
});
