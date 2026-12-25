export const VOICE_BUFFER_LIMITS = {
  frameHeaderBytes: 11,
  speakerBytesPerSecond: 16 * 1024,
  smallestShareMb: 8,
  largestShareMb: 512,
  longestWindowSeconds: 300,
} as const;

export const LIVE_SEGMENT_TIMING = {
  shortestMs: 10_000,
  longestMs: 30_000,
  pauseMs: 1500,
  tickMs: 1000,
} as const;

export const WATCH_LIST_REFRESH_MS = 10_000;

export function segmentDueMs(speechMs: number): number {
  return Math.max(LIVE_SEGMENT_TIMING.shortestMs, speechMs + LIVE_SEGMENT_TIMING.pauseMs) + LIVE_SEGMENT_TIMING.tickMs;
}
