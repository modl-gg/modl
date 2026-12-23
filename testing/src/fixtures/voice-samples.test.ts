import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { CHECKSUM_FILE, OUTPUT_DIR, PROBE_RESOURCE, PROBE_SAMPLE, sampleFiles } from "./voice-samples";

function sha256(path: string): string {
  return createHash("sha256").update(readFileSync(path)).digest("hex");
}

function listedDigests(): Map<string, string> {
  return new Map(readFileSync(join(OUTPUT_DIR, CHECKSUM_FILE), "utf8").trim().split("\n").map((line) => {
    const [digest, file] = line.split(/\s+/u);
    return [file ?? "", digest ?? ""] as const;
  }));
}

const rendered = { skip: !existsSync(OUTPUT_DIR) };

await test("committed voice samples match their checksums and nothing else is in the folder", rendered, () => {
  const listed = listedDigests();

  assert.deepEqual([...listed.keys()].sort(), sampleFiles().sort());
  assert.deepEqual(readdirSync(OUTPUT_DIR).filter((file) => file !== CHECKSUM_FILE).sort(), sampleFiles().sort());
  for (const [file, digest] of listed) {
    assert.equal(sha256(join(OUTPUT_DIR, file)), digest, file);
  }
});

await test("the backend transcription probe is the rendered probe sample", rendered, () => {
  assert.equal(sha256(PROBE_RESOURCE), listedDigests().get(`${PROBE_SAMPLE}.opus`));
});
