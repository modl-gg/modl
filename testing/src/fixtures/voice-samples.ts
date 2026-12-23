import { join } from "node:path";
import { HARNESS_ROOT, REPO_ROOT } from "../lib/paths";

export const OUTPUT_DIR = join(HARNESS_ROOT, "fixtures", "voice");
export const PROBE_RESOURCE = join(REPO_ROOT, "backend", "src", "main", "resources", "gg", "modl", "backend", "transcription",
  "transcription-probe.opus");
export const CHECKSUM_FILE = "SHA256SUMS";
export const PROBE_SAMPLE = "probe";

export const SAMPLES: readonly { name: string; speech: string | null }[] = [
  { name: PROBE_SAMPLE, speech: "modl voice test banana seven" },
  { name: "pangram", speech: "the quick brown fox jumps over the lazy dog" },
  { name: "pink-noise", speech: null },
];

export function sampleFiles(): string[] {
  return SAMPLES.flatMap((sample) => [`${sample.name}.opus`, `${sample.name}.packets`]);
}
