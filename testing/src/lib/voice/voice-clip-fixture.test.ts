import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { REPO_ROOT } from "../paths";
import { voiceClipFixture } from "./voice-clip-fixture";

const GOLDEN = join(REPO_ROOT, "libs", "voice-format", "src", "test", "resources", "gg", "modl", "voice", "format", "golden-v1.modlvoice");

await test("the seed clip writer reproduces the Java writer's golden archive byte for byte", () => {
  const fixture = voiceClipFixture(
    { uuid: "00000000-0000-4000-8000-000000000001", name: "Target" },
    { uuid: "00000000-0000-4000-8000-000000000002", name: "+Bedrock_Friend" },
    1_750_000_000_000,
    "survival",
  );
  assert.ok(fixture.bytes.equals(readFileSync(GOLDEN)));
});
