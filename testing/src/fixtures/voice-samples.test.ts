import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { CHECKSUM_FILE, OUTPUT_DIR, sampleFiles } from "./voice-samples";

await test("committed voice samples match their checksums and nothing else is in the folder", { skip: !existsSync(OUTPUT_DIR) }, () => {
  const listed = new Map(readFileSync(join(OUTPUT_DIR, CHECKSUM_FILE), "utf8").trim().split("\n").map((line) => {
    const [digest, file] = line.split(/\s+/u);
    return [file ?? "", digest ?? ""] as const;
  }));

  assert.deepEqual([...listed.keys()].sort(), sampleFiles().sort());
  assert.deepEqual(readdirSync(OUTPUT_DIR).filter((file) => file !== CHECKSUM_FILE).sort(), sampleFiles().sort());
  for (const [file, digest] of listed) {
    assert.equal(createHash("sha256").update(readFileSync(join(OUTPUT_DIR, file))).digest("hex"), digest, file);
  }
});
