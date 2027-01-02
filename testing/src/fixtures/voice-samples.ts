import { join } from "node:path";
import { HARNESS_ROOT, REPO_ROOT } from "../lib/paths";
import type { VoiceSampleName } from "../lib/voice/samples";

export const OUTPUT_DIR = join(HARNESS_ROOT, "fixtures", "voice");
export const PROBE_RESOURCE = join(REPO_ROOT, "backend", "src", "main", "resources", "gg", "modl", "backend", "transcription",
  "transcription-probe.opus");
export const CHECKSUM_FILE = "SHA256SUMS";
export const PROBE_SAMPLE = "probe";

export type SampleSource = { kind: "speech"; phrase: string } | { kind: "pink-noise"; seconds: number };

export interface VoiceSample {
  name: VoiceSampleName;
  source: SampleSource;
  encoding: string;
}

const SPEECH_ENCODING = "--bitrate 24";
const DENSE_ENCODING = "--hard-cbr --bitrate 112";

export const SAMPLES: readonly VoiceSample[] = [
  { name: PROBE_SAMPLE, source: { kind: "speech", phrase: "modl voice test banana seven" }, encoding: SPEECH_ENCODING },
  { name: "pangram", source: { kind: "speech", phrase: "the quick brown fox jumps over the lazy dog" }, encoding: SPEECH_ENCODING },
  { name: "pink-noise", source: { kind: "pink-noise", seconds: 30 }, encoding: SPEECH_ENCODING },
  { name: "dense-noise", source: { kind: "pink-noise", seconds: 5 }, encoding: DENSE_ENCODING },
];

export function sampleFiles(): string[] {
  return SAMPLES.flatMap((sample) => [`${sample.name}.opus`, `${sample.name}.packets`]);
}
