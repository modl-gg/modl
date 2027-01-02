import type { Environment } from "../lib/environment/environment";
import type { Ffmpeg } from "./ffmpeg";
import type { Logger } from "../lib/log";
import type { TopologyName } from "../lib/environment/state";
import type { StepLabel } from "./labels";
import type { Segment, SpokenClip } from "./studio/segment";
import type { Studio } from "./studio/studio";

export interface VideoContext {
  readonly environment: Environment;
  readonly studio: Studio;
  readonly logger: Logger;
  readonly workDir: string;
  readonly ffmpeg: Ffmpeg;
  text(label: StepLabel): string;
  speech(line: string): SpokenClip;
}

interface VideoBase {
  readonly id: string;
  readonly title: string;
  readonly wikiPage: string;
  readonly topology: TopologyName;
  readonly realClient?: boolean;
  readonly labels: readonly StepLabel[];
  record(context: VideoContext): Promise<Segment[]>;
}

export interface LabelledVideo extends VideoBase {
  readonly presentation: "labels";
}

export interface NarratedVideo extends VideoBase {
  readonly presentation: "narrated";
  readonly narration: readonly string[];
}

export type VideoDefinition = LabelledVideo | NarratedVideo;
