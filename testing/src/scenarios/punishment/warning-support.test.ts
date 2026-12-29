import assert from "node:assert/strict";
import test from "node:test";
import type { CapturedMessage } from "../../lib/bot/bot";
import { shownWarnings } from "./warning-support";

const HEADER = "You have received a warning from Console.";

function history(...texts: string[]): { messagesSince: (seq: number) => CapturedMessage[] } {
  const messages = texts.map((text, index) => ({ seq: index + 1, at: 0, position: "system", text, json: "" }));
  return { messagesSince: (seq) => messages.filter((message) => message.seq > seq) };
}

await test("a warning is counted once whether its reason comes in the same message or in the next one", () => {
  const inOne = shownWarnings(history(`${HEADER}\nReason: griefing`), 0, "griefing");
  const split = shownWarnings(history(HEADER, "Reason: griefing"), 0, "griefing");
  for (const shown of [inOne, split]) assert.deepEqual([shown.notices, shown.withReason], [1, 1]);
});

await test("another reason counts as a warning but not for the reason asked for", () => {
  const shown = shownWarnings(history(HEADER, "Reason: spam", "<Steve> griefing"), 0, "griefing");
  assert.deepEqual([shown.notices, shown.withReason], [1, 0]);
});

await test("a repeated warning is counted twice, and messages up to the mark are left out", () => {
  const bot = history(`${HEADER}\nReason: griefing`, `${HEADER}\nReason: griefing`);
  assert.equal(shownWarnings(bot, 0, "griefing").withReason, 2);
  assert.equal(shownWarnings(bot, 1, "griefing").withReason, 1);
});
