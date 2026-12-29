import assert from "node:assert/strict";
import test from "node:test";
import { AiEndpoints } from "./ai-contract";
import { changeAiModeration, CHAT_ABUSE_OFFERED, restoreAiModeration, type SettingsRequest } from "./ai-moderation-settings";

function recordingPanel(current: object): { request: SettingsRequest; sent: unknown[] } {
  const sent: unknown[] = [];
  return {
    sent,
    request: async (method, path, json) => {
      sent.push(json === undefined ? [method, path] : [method, path, json]);
      return Promise.resolve({ json: current });
    },
  };
}

await test("a change names the version it was read at", async () => {
  const panel = recordingPanel({ version: 7 });

  await changeAiModeration(panel.request, { aiPunishmentConfigsUpdate: CHAT_ABUSE_OFFERED });

  assert.deepEqual(panel.sent, [
    ["GET", AiEndpoints.moderation],
    ["PATCH", AiEndpoints.moderation, { aiPunishmentConfigsUpdate: CHAT_ABUSE_OFFERED, expectedVersion: 7 }],
  ]);
});

await test("a restore puts every changed choice back at the current version", async () => {
  const panel = recordingPanel({ version: 9, enableAIReview: true, enableAutomatedActions: true });
  const configs = { 8: { id: "8", enabled: true } };

  await restoreAiModeration(panel.request, { version: 7, enableAIReview: true, aiPunishmentConfigs: configs });

  assert.deepEqual(panel.sent.at(-1), ["PATCH", AiEndpoints.moderation, {
    enableAIReview: true, enableAutomatedActions: false, aiPunishmentConfigsUpdate: { configs }, expectedVersion: 9,
  }]);
});
