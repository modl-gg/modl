import { LIVE_SEGMENT_TIMING } from "./recorder-limits";
import { OPUS_FRAME_MS, opusSample, type VoiceSampleName } from "./samples";

const CONTAINER_ALLOWANCE = 1.1;
const DELIVERED_SHARE = 0.5;

function spokenBytes(sample: VoiceSampleName, rounds: number): number {
  const frames = Array.from({ length: rounds }, () => opusSample(sample)).flat().slice(0, LIVE_SEGMENT_TIMING.longestMs / OPUS_FRAME_MS);
  return frames.reduce((total, frame) => total + frame.length, 0);
}

export function largestSegmentBytes(sample: VoiceSampleName, rounds = 1): number {
  return Math.ceil(spokenBytes(sample, rounds) * CONTAINER_ALLOWANCE);
}

export function smallestSegmentBytes(sample: VoiceSampleName, rounds = 1): number {
  return Math.floor(spokenBytes(sample, rounds) * DELIVERED_SHARE);
}
