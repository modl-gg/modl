import assert from "node:assert/strict";
import { join } from "node:path";
import test from "node:test";
import { TranscriptionMessages } from "./contract";
import { REPO_ROOT } from "../paths";
import { constant } from "./product-sources";

const NOTICE = join(REPO_ROOT, "backend/src/main/java/gg/modl/backend/transcription/job/TranscriptionPauseNotice.java");
const REASONS = ["NOT_READY", "BUDGET", "PROVIDER_FAILING", "CONFIGURATION"] as const;

await test("every transcription pause line the backend prints matches its harness pattern", () => {
  const template = constant(NOTICE, "PAUSED");
  for (const reason of REASONS) {
    const line = template.replace("{}", constant(NOTICE, reason));
    assert.match(line, TranscriptionMessages.paused, `${reason}: ${line}`);
  }
});
