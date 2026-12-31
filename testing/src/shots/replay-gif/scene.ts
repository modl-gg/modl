import type { Point } from "../../lib/duel/aim";
import { bestSpot, type Clip } from "./camera";
import { isCloseDuel, lastDuel } from "./clip";
import { everyHitPushes, pushes, requireKnockback } from "./push";
import type { FighterTrack } from "./track";

export interface Scene {
  readonly clip: Clip;
  readonly spot: Point;
}

export function sceneWorthFilming(tracks: readonly FighterTrack[]): Scene | null {
  const clip = lastDuel(tracks);
  if (clip === null || !isCloseDuel(tracks, clip)) return null;
  const felt = pushes(tracks, clip);
  requireKnockback(felt);
  if (!everyHitPushes(felt)) return null;
  const spot = bestSpot(tracks, clip);
  return spot === null ? null : { clip, spot };
}
