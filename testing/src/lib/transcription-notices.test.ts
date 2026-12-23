import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { TranscriptionMessages } from "./contract";
import { REPO_ROOT } from "./paths";

const NOTICE = join(REPO_ROOT, "backend/src/main/java/gg/modl/backend/transcription/job/TranscriptionPauseNotice.java");
const REASONS = ["NOT_READY", "BUDGET", "PROVIDER_FAILING", "CONFIGURATION"] as const;

function constant(name: string): string {
  const match = new RegExp(`\\b${name}\\s*=\\s*"((?:[^"\\\\]|\\\\.)*)";`).exec(readFileSync(NOTICE, "utf8"));
  assert.ok(match?.[1] !== undefined, `${NOTICE} has no constant ${name}`);
  return match[1];
}

await test("every transcription pause line the backend prints matches its harness pattern", () => {
  const template = constant("PAUSED");
  for (const reason of REASONS) {
    const line = template.replace("{}", constant(reason));
    assert.match(line, TranscriptionMessages.paused, `${reason}: ${line}`);
  }
});
