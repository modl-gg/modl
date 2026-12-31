import type { Clip } from "./camera";
import type { FighterTrack } from "./track";

const LEAD_IN_MS = 1700;
const KILL_SHOWN_MS = 200;
const LONGEST_LULL_MS = 6000;
const SHORTEST_CLIP_MS = 5400;
const LONGEST_CLIP_MS = 9400;
const LEAST_HITS_EACH = 2;

export function lastDuel(tracks: readonly FighterTrack[]): Clip | null {
  const died = Math.max(...tracks.map(({ diedAt }) => diedAt ?? -Infinity));
  if (!Number.isFinite(died)) return null;
  const blows = tracks.flatMap(({ hurts }) => hurts).filter((hurt) => hurt <= died).sort((left, right) => right - left);
  let first = died;
  for (const blow of blows) {
    if (first - blow > LONGEST_LULL_MS) break;
    first = blow;
  }
  return { startMs: Math.max(0, first - LEAD_IN_MS), endMs: died + KILL_SHOWN_MS };
}

export function isCloseDuel(tracks: readonly FighterTrack[], { startMs, endMs }: Clip): boolean {
  const length = endMs - startMs;
  const hitEach = tracks.every(({ hurts }) => hurts.filter((hurt) => hurt >= startMs && hurt <= endMs).length >= LEAST_HITS_EACH);
  return hitEach && length >= SHORTEST_CLIP_MS && length <= LONGEST_CLIP_MS;
}
