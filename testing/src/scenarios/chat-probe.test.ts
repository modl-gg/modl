import assert from "node:assert/strict";
import test from "node:test";
import { toldMuted } from "./chat-probe";

await test("the lines a muted player gets count as being told", () => {
  for (const line of ["You are muted.", "You are muted in chat (#AB12).", "You are permanently muted in chat and voice chat", "You have been temporarily muted in chat for 1h"]) {
    assert.ok(toldMuted([line]), line);
  }
});

await test("a player name, a chat echo, and a public announcement do not", () => {
  for (const line of ["<Mute1a2b> probe-1a2b", "Mute1a2b joined the game", "Mute1a2b has been muted.", "[Muted Player] Mute1a2b is currently muted and cannot respond to chat."]) {
    assert.ok(!toldMuted([line]), line);
  }
});

await test("the voice mute notice does not, because it says nothing about chat", () => {
  assert.ok(!toldMuted(["You are muted in voice chat for 20s."]));
});
