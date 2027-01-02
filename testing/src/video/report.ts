import type { MixQa } from "./audio/mix-qa";
import type { VideoFile } from "./composer";
import type { VoiceTiming } from "./narration-plan";
import type { ProducedLoudness } from "./production";

export interface VideoReport extends VideoFile {
  id: string;
  title: string;
  wikiPage: string;
  contactSheets: string[];
  warnings: string[];
  timing: VoiceTiming[];
  loudness: ProducedLoudness | null;
  audioQa: MixQa | null;
}
