import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { CALIBRATION_DIR, calibrationFiles, CHECKSUM_FILE, OUTPUT_DIR, PROBE_RESOURCE, PROBE_SAMPLE, sampleFiles } from "./voice-samples";

const CALIBRATION_README = "README.md";
const CALIBRATION_MISSING = existsSync(join(CALIBRATION_DIR, CHECKSUM_FILE)) ? false : "not rendered; run npm run fixture:voice -- --calibration";

function sha256(path: string): string {
  return createHash("sha256").update(readFileSync(path)).digest("hex");
}

function listedDigests(folder = OUTPUT_DIR): Map<string, string> {
  return new Map(readFileSync(join(folder, CHECKSUM_FILE), "utf8").trim().split("\n").map((line) => {
    const [digest, file] = line.split(/\s+/u);
    return [file ?? "", digest ?? ""] as const;
  }));
}

await test("committed voice samples match their checksums and nothing else is in the folder", () => {
  const listed = listedDigests();

  assert.deepEqual([...listed.keys()].sort(), sampleFiles().sort());
  assert.deepEqual(readdirSync(OUTPUT_DIR).filter((file) => file !== CHECKSUM_FILE).sort(), sampleFiles().sort());
  for (const [file, digest] of listed) {
    assert.equal(sha256(join(OUTPUT_DIR, file)), digest, file);
  }
});

await test("the client encoder samples match their checksums and nothing else is in the folder", { skip: CALIBRATION_MISSING }, () => {
  const listed = listedDigests(CALIBRATION_DIR);

  assert.deepEqual([...listed.keys()].sort(), calibrationFiles().sort());
  assert.deepEqual(readdirSync(CALIBRATION_DIR).filter((file) => file !== CHECKSUM_FILE && file !== CALIBRATION_README).sort(),
    calibrationFiles().sort());
  for (const [file, digest] of listed) {
    assert.equal(sha256(join(CALIBRATION_DIR, file)), digest, file);
  }
});

await test("the backend transcription probe is the rendered probe sample", () => {
  assert.equal(sha256(PROBE_RESOURCE), listedDigests().get(`${PROBE_SAMPLE}.opus`));
});
