import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { REPO_ROOT } from "../paths";
import { LIVE_SEGMENT_TIMING, segmentDueMs, VOICE_BUFFER_LIMITS, WATCH_LIST_REFRESH_MS } from "./recorder-limits";

const RECORDING = "libs/voice-recording/src/main/java/gg/modl/voice/recording";
const SPEAKER_RING = `${RECORDING}/SpeakerRing.java`;
const SEGMENTER = `${RECORDING}/UtteranceSegmenter.java`;
const LIVE_VOICE = "minecraft/server-features/src/main/java/gg/modl/minecraft/features/voice/live/LiveVoice.java";
const LIVE_SETTINGS = "backend/src/main/java/gg/modl/backend/livemoderation/settings/LiveModerationSettingsService.java";
const WATCH_LIST_JOB = "backend/src/main/java/gg/modl/backend/livemoderation/voice/LiveWatchListJob.java";
const NUMBER_SETTINGS = "libs/voice-format/src/main/java/gg/modl/voice/settings/VoiceNumberSetting.java";

function source(path: string): string {
  return readFileSync(join(REPO_ROOT, path), "utf8");
}

function constant(path: string, name: string): number {
  const declared = new RegExp(`\\b(?:int|long) ${name}\\s*=\\s*([\\d_]+)L?(?:\\s*\\*\\s*([\\d_]+)L?)?;`).exec(source(path));
  assert.ok(declared?.[1] !== undefined, `${path} has no number ${name}`);
  return numberOf(declared[1]) * numberOf(declared[2] ?? "1");
}

function bounds(name: string): { min: number; max: number } {
  const declared = new RegExp(`\\b${name}\\((\\d+),\\s*(\\d+),`).exec(source(NUMBER_SETTINGS));
  assert.ok(declared?.[1] !== undefined && declared[2] !== undefined, `${NUMBER_SETTINGS} has no setting ${name}`);
  return { min: Number(declared[1]), max: Number(declared[2]) };
}

function numberOf(digits: string): number {
  return Number(digits.replaceAll("_", ""));
}

await test("the voice buffer limits are the ones of the recorder and its settings", () => {
  assert.equal(VOICE_BUFFER_LIMITS.frameHeaderBytes, constant(SPEAKER_RING, "HEADER_BYTES"));
  assert.equal(VOICE_BUFFER_LIMITS.speakerBytesPerSecond, constant(SPEAKER_RING, "MAX_BYTES_PER_SECOND"));
  assert.deepEqual({ min: VOICE_BUFFER_LIMITS.smallestShareMb, max: VOICE_BUFFER_LIMITS.largestShareMb }, bounds("MEMORY_SHARE_MB"));
  assert.equal(VOICE_BUFFER_LIMITS.longestWindowSeconds, bounds("WINDOW_SECONDS").max);
});

await test("the live segment timing is the one of the segmenter, the live settings, and the live voice tick", () => {
  assert.equal(LIVE_SEGMENT_TIMING.shortestMs, constant(SEGMENTER, "MIN_SEGMENT_MS"));
  assert.equal(LIVE_SEGMENT_TIMING.shortestMs, constant(LIVE_SETTINGS, "SEGMENT_MIN_SECONDS") * 1000);
  assert.equal(LIVE_SEGMENT_TIMING.longestMs, constant(SEGMENTER, "MAX_SEGMENT_MS"));
  assert.equal(LIVE_SEGMENT_TIMING.longestMs, constant(LIVE_SETTINGS, "SEGMENT_MAX_SECONDS") * 1000);
  assert.equal(LIVE_SEGMENT_TIMING.pauseMs, constant(SEGMENTER, "PAUSE_MS"));
  assert.equal(LIVE_SEGMENT_TIMING.tickMs, constant(LIVE_VOICE, "TICK_SECONDS") * 1000);
});

await test("the watch list refresh is the schedule of its job", () => {
  const delay = /fixedDelayString = "PT(\d+)S"/.exec(source(WATCH_LIST_JOB));
  assert.ok(delay?.[1] !== undefined, `${WATCH_LIST_JOB} has no fixed delay in seconds`);
  assert.equal(WATCH_LIST_REFRESH_MS, Number(delay[1]) * 1000);
});

await test("a segment is due after the shortest length or the pause after longer speech", () => {
  assert.equal(segmentDueMs(2000), 11_000);
  assert.equal(segmentDueMs(12_000), 14_500);
});
