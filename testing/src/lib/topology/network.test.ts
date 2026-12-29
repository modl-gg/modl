import assert from "node:assert/strict";
import test from "node:test";
import { memberConnectPath, wrongMemberMode } from "./network";

await test("members take their key by reload, and by restart where a voice chat runs", () => {
  assert.equal(memberConnectPath({ voice: "none" }), "reload");
  assert.equal(memberConnectPath({ voice: "svc" }), "restart");
  assert.equal(memberConnectPath({ voice: "plasmo" }), "restart");
});

await test("a member that did not detect the proxy forwarding is refused by name and mode", () => {
  const wrong = { server: "lobby", firstStart: true, writtenMode: "embedded", autoDetected: false };
  assert.match(wrongMemberMode(wrong) ?? "", /^lobby wrote mode: embedded instead of behind-proxy on its first start/);
  assert.match(wrongMemberMode({ ...wrong, firstStart: false }) ?? "", /^lobby has mode: embedded instead of behind-proxy/);
});

await test("a member in behind-proxy mode passes, and one without a mode is left to its own failure line", () => {
  const detected = { server: "lobby", firstStart: true, writtenMode: "behind-proxy", autoDetected: true };
  assert.equal(wrongMemberMode(detected), null);
  assert.equal(wrongMemberMode({ ...detected, writtenMode: null, autoDetected: false }), null);
});
