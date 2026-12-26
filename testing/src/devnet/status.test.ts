import assert from "node:assert/strict";
import test from "node:test";
import { CORE_STATUS, latestStatus, MEMBER_STATUS } from "./status";

const LOST = "[12:00:05 WARN]: [modl] Lost the connection to the modl server at http://proxy:18200; reconnecting.";
const RESTORED = "[12:00:09 INFO]: [modl] Connected to the modl server at http://proxy:18200.";
const REJECTED = "[12:00:12 WARN]: [modl] The modl server at http://proxy:18200 rejected the API key";
const OTHER = "[12:00:13 INFO]: Done (1.2s)! For help, type \"help\"";

await test("a core that lost the panel is reconnecting until the link is back", () => {
  assert.equal(latestStatus([LOST, OTHER], CORE_STATUS, "starting"), "reconnecting to the panel");
  assert.equal(latestStatus([LOST, RESTORED, OTHER], CORE_STATUS, "starting"), "running");
});

await test("the last status line decides", () => {
  assert.equal(latestStatus([RESTORED, REJECTED], CORE_STATUS, "starting"), "key rejected");
  assert.equal(latestStatus([REJECTED, RESTORED], CORE_STATUS, "starting"), "running");
});

await test("a console without a status line keeps the fallback", () => {
  assert.equal(latestStatus([OTHER], MEMBER_STATUS, "starting"), "starting");
});
