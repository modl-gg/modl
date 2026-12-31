import type { HandStyle } from "./aim";
import type { Range } from "./chance";
import type { FootworkStyle } from "./footwork";
import type { SwingStyle } from "./sword";

export interface DuelStyle {
  readonly reactionTicks: number;
  readonly aimHeight: number;
  readonly aimDrift: number;
  readonly startTicks: number;
  readonly staggerTicks: Range;
  readonly hopChance: number;
  readonly hand: HandStyle;
  readonly feet: FootworkStyle;
  readonly sword: SwingStyle;
}

export const PRESSING: DuelStyle = {
  reactionTicks: 3,
  aimHeight: 1.3,
  aimDrift: 0.19,
  startTicks: 6,
  staggerTicks: [5, 9],
  hopChance: 0.03,
  hand: { quickness: 11, damping: 0.85, tracking: 0.75, fastestTurn: 7 },
  feet: { strikeDistance: 2.3, waitDistance: 2.8, stepInTicks: 6, strafeTicks: [7, 20], restChance: 0.2, stepOutChance: 0.25, stepOutTicks: [4, 8] },
  sword: { hesitationTicks: [0, 4], rushChance: 0.15, criticalChance: 0.18, flinchTicks: [0, 2] },
};

export const PATIENT: DuelStyle = {
  reactionTicks: 4,
  aimHeight: 1.1,
  aimDrift: 0.22,
  startTicks: 17,
  staggerTicks: [5, 10],
  hopChance: 0.008,
  hand: { quickness: 8.5, damping: 0.95, tracking: 0.65, fastestTurn: 6 },
  feet: { strikeDistance: 2.6, waitDistance: 3.6, stepInTicks: 5, strafeTicks: [14, 34], restChance: 0.35, stepOutChance: 0.5, stepOutTicks: [6, 13] },
  sword: { hesitationTicks: [1, 6], rushChance: 0.08, criticalChance: 0.22, flinchTicks: [0, 5] },
};
