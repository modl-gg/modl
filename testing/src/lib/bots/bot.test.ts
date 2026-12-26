import assert from "node:assert/strict";
import test from "node:test";
import { createLogger } from "../log";
import { sleep } from "../util";
import { TestBot } from "./bot";

const WINDOW_TIMEOUT_MS = 20;
const LATE_REJECTION_MS = 50;
const NOT_CONNECTED = /bot Absent is not connected/;

function absentBot(): TestBot {
  return new TestBot("Absent", { host: "127.0.0.1", port: 1, version: "1.21.11", joinTimeoutMs: 1_000 }, createLogger("bot-test"));
}

await test("a bot that is not connected fails to open a window at once and leaves no unhandled rejection", async (t) => {
  const unhandled: unknown[] = [];
  const record = (reason: unknown): void => {
    unhandled.push(reason);
  };
  process.on("unhandledRejection", record);
  t.after(() => process.off("unhandledRejection", record));

  await assert.rejects(absentBot().openWindow("/x", WINDOW_TIMEOUT_MS), NOT_CONNECTED);
  await assert.rejects(absentBot().clickAndAwaitWindow(3, WINDOW_TIMEOUT_MS), NOT_CONNECTED);
  await sleep(LATE_REJECTION_MS);

  assert.deepEqual(unhandled, []);
});

await test("a command to a bot that is not connected is refused before anything is awaited", async () => {
  await assert.rejects(absentBot().commandReply("/modl", /anything/), NOT_CONNECTED);
});
