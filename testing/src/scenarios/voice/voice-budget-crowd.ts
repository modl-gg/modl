import { VOICE_BUFFER_LIMITS } from "../../lib/voice/recorder-limits";
import type { VoiceSampleName } from "../../lib/voice/samples";

const SAMPLE: VoiceSampleName = "dense-noise";

export const BUDGET_CROWD = {
  sample: SAMPLE,
  speakers: 16,
  shareMb: VOICE_BUFFER_LIMITS.smallestShareMb,
  windowSeconds: VOICE_BUFFER_LIMITS.longestWindowSeconds,
  overfill: 1.5,
} as const;
