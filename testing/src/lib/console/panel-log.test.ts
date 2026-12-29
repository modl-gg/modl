import assert from "node:assert/strict";
import test from "node:test";
import { AI_STUB_KEY_PREFIX } from "../ai/ai-stub";
import { lastWholeLines, withoutSecrets } from "./panel-log";

await test("a long panel log keeps its last whole lines", () => {
  assert.equal(lastWholeLines("first\nsecond\nthird\n", 100), "first\nsecond\nthird\n");
  assert.equal(lastWholeLines("first\nsecond\nthird\n", 10), "third\n");
});

await test("known secrets, printed codes and issued keys never reach the kept log", () => {
  const written = [
    "refused the key 0123456789abcdef",
    "Login code for owner@modl.test: 123456 (valid 15 minutes)",
    "Staff invitation for staff@modl.test: http://127.0.0.1:18123/accept?token=abc",
    "Setup code: ABCD-EFGH. Open http://127.0.0.1:18123/setup and enter it (valid 1 hour).",
    "Owner sign-in code: JKLM-NPQR. Open http://127.0.0.1:18123/setup and enter it (valid 1 hour).",
    "server key msk_AbC-d_9 is revoked",
    `the provider refused ${AI_STUB_KEY_PREFIX}00ff`,
    "Started in 4.2 seconds",
  ].join("\n");
  assert.equal(withoutSecrets(written, ["0123456789abcdef", ""]), [
    "refused the key <redacted>",
    "Login code for owner@modl.test: <redacted> (valid 15 minutes)",
    "Staff invitation for staff@modl.test: <redacted>",
    "Setup code: <redacted> Open http://127.0.0.1:18123/setup and enter it (valid 1 hour).",
    "Owner sign-in code: <redacted> Open http://127.0.0.1:18123/setup and enter it (valid 1 hour).",
    "server key <redacted> is revoked",
    "the provider refused <redacted>",
    "Started in 4.2 seconds",
  ].join("\n"));
});
