import { encryptAudio } from "./plasmo-client";
import { VOICE_BUFFER_LIMITS } from "./recorder-limits";
import { OPUS_FRAME_MS } from "./samples";

const FRAMES_PER_SECOND = 1000 / OPUS_FRAME_MS;
const BYTES_PER_MEGABYTE = 1024 * 1024;
const SIZING_KEY = Buffer.alloc(16);

export interface OverfillRequest {
  sample: readonly Buffer[];
  speakers: number;
  shareMb: number;
  windowSeconds: number;
  overfill: number;
}

export interface CrowdSpeech {
  framesPerSpeaker: number;
  seconds: number;
  speechMegabytes: number;
  storedBytesPerSpeaker: number;
}

export function largestStoredFrameBytes(sample: readonly Buffer[]): number {
  return sample.reduce((largest, frame) =>
    Math.max(largest, VOICE_BUFFER_LIMITS.frameHeaderBytes + Math.max(frame.length, encryptAudio(SIZING_KEY, frame).length)), 0);
}

export function speakerWindowBytes(windowSeconds: number): number {
  return windowSeconds * VOICE_BUFFER_LIMITS.speakerBytesPerSecond;
}

export function speechThatOverfills(request: OverfillRequest): CrowdSpeech {
  const { sample, speakers, shareMb, windowSeconds, overfill } = request;
  if (sample.length === 0) throw new Error("a voice sample without frames cannot fill the voice buffer");
  const meanFrameBytes = sample.reduce((total, frame) => total + frame.length, 0) / sample.length;
  const framesPerSpeaker = Math.ceil((shareMb * BYTES_PER_MEGABYTE * overfill) / (speakers * meanFrameBytes));
  const seconds = framesPerSpeaker / FRAMES_PER_SECOND;
  const storedBytesPerSpeaker = framesPerSpeaker * largestStoredFrameBytes(sample);
  const speakerLimitBytes = speakerWindowBytes(windowSeconds);
  if (storedBytesPerSpeaker > speakerLimitBytes) {
    throw new Error(`each speaker would store ${String(storedBytesPerSpeaker)} bytes, over the ${String(speakerLimitBytes)} one speaker may keep in the ${String(windowSeconds)} second window, `
      + "so the limit per speaker would drop speech instead of the shared buffer");
  }
  if (seconds > windowSeconds) {
    throw new Error(`${String(speakers)} speakers need ${seconds.toFixed(0)} seconds to fill the share, longer than the ${String(windowSeconds)} second window, `
      + "so speech would expire before the shared buffer overflows");
  }
  return { framesPerSpeaker, seconds, speechMegabytes: (framesPerSpeaker * speakers * meanFrameBytes) / BYTES_PER_MEGABYTE, storedBytesPerSpeaker };
}
