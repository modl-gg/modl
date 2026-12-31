import { Hand, wrapAngle, type HandStyle, type Look, type Point } from "../../lib/duel/aim";
import { sampleAt, type FighterTrack } from "./track";

export interface Clip {
  readonly startMs: number;
  readonly endMs: number;
}

export interface CameraPose {
  readonly at: Point;
  readonly yaw: number;
  readonly pitch: number;
}

const DEGREES = 180 / Math.PI;
const EYE_HEIGHT = 1.62;
const DISTANCES = [4.5, 5.25, 6, 6.75, 7.5] as const;
const CLOSE_UP = 5.2;
const DISTANCE_WEIGHT = 4;
const HEIGHT = 2.2;
const AIM_HEIGHT = 1.05;
const DIRECTIONS = 24;
const CHECK_EVERY_MS = 100;
const CLEARLY_APART = 22;
const WIDEST_VIEW = 38;
const CUT_OFF_WEIGHT = 8;
const TOO_NEAR = 3.8;
const EVEN_SIZES = 1.8;
const LOPSIDED_WEIGHT = 25;
const COVERED_DEGREES = 7;
const LONGEST_COVERED_MS = 700;
const MOST_COVERED = 0.16;
const NEAREST_FIGHTER = 2.9;
const MOST_LOPSIDED = 2.4;
const EDGE_OF_VIEW = 45;
const NEARNESS_WEIGHT = 20;
const LAG_MS = 160;
const STARTS_MOVING = 11;
const STOPS_MOVING = 1.5;
const OPERATOR_HAND: HandStyle = { quickness: 4.5, damping: 1, tracking: 0.5, fastestTurn: 1.2 };

export function eyeOf(track: FighterTrack, timeMs: number): Point {
  const { x, y, z } = sampleAt(track, timeMs);
  return { x, y: y + EYE_HEIGHT, z };
}

export function viewTowards(from: Point, to: Point): { yaw: number; pitch: number; distance: number } {
  const dx = to.x - from.x;
  const dy = to.y - from.y;
  const dz = to.z - from.z;
  return { yaw: Math.atan2(-dx, dz) * DEGREES, pitch: -Math.atan2(dy, Math.hypot(dx, dz)) * DEGREES, distance: Math.hypot(dx, dy, dz) };
}

export function betweenFighters(tracks: readonly FighterTrack[], timeMs: number): Point {
  const spots = tracks.map((track) => sampleAt(track, timeMs));
  const mean = (pick: (point: Point) => number): number => spots.reduce((sum, spot) => sum + pick(spot), 0) / spots.length;
  return { x: mean(({ x }) => x), y: mean(({ y }) => y) + AIM_HEIGHT, z: mean(({ z }) => z) };
}

export function turnBetween(from: number, to: number): number {
  return wrapAngle((to - from) / DEGREES) * DEGREES;
}

interface Framing {
  readonly sides: readonly number[];
  readonly apart: number;
  readonly nearest: number;
  readonly lopsided: number;
  readonly middle: number;
}

function framingAt(at: Point, tracks: readonly FighterTrack[], timeMs: number): Framing {
  const middle = viewTowards(at, betweenFighters(tracks, timeMs));
  const views = tracks.map((track) => viewTowards(at, eyeOf(track, timeMs)));
  const sides = views.map(({ yaw }) => turnBetween(middle.yaw, yaw));
  const distances = views.map(({ distance }) => distance);
  const nearest = Math.min(...distances);
  return { sides, apart: Math.max(...sides) - Math.min(...sides), nearest, lopsided: Math.max(...distances) / nearest, middle: middle.distance };
}

function viewScore(at: Point, tracks: readonly FighterTrack[], clip: Clip): number {
  let score = 0;
  for (let timeMs = clip.startMs; timeMs <= clip.endMs; timeMs += CHECK_EVERY_MS) {
    const { sides, apart, nearest, lopsided, middle } = framingAt(at, tracks, timeMs);
    score += Math.min(apart, CLEARLY_APART);
    score -= Math.max(0, Math.max(...sides.map(Math.abs)) - WIDEST_VIEW) * CUT_OFF_WEIGHT;
    score -= Math.abs(middle - CLOSE_UP) * DISTANCE_WEIGHT;
    score -= Math.max(0, TOO_NEAR - nearest) * NEARNESS_WEIGHT;
    score -= Math.max(0, lopsided - EVEN_SIZES) * LOPSIDED_WEIGHT;
  }
  return score;
}

export function showsBothFighters(at: Point, tracks: readonly FighterTrack[], { startMs, endMs }: Clip): boolean {
  let covered = 0;
  let coveredInARow = 0;
  for (let timeMs = startMs; timeMs <= endMs; timeMs += CHECK_EVERY_MS) {
    const { sides, apart, nearest, lopsided } = framingAt(at, tracks, timeMs);
    if (nearest < NEAREST_FIGHTER || lopsided > MOST_LOPSIDED || sides.some((side) => Math.abs(side) > EDGE_OF_VIEW)) return false;
    coveredInARow = apart < COVERED_DEGREES ? coveredInARow + CHECK_EVERY_MS : 0;
    if (coveredInARow > 0) covered += CHECK_EVERY_MS;
    if (coveredInARow > LONGEST_COVERED_MS) return false;
  }
  return covered <= (endMs - startMs) * MOST_COVERED;
}

export function bestSpot(tracks: readonly FighterTrack[], clip: Clip): Point | null {
  const middle = betweenFighters(tracks, (clip.startMs + clip.endMs) / 2);
  const spots = DISTANCES.flatMap((distance) => Array.from({ length: DIRECTIONS }, (_, index) => {
    const angle = (index / DIRECTIONS) * Math.PI * 2;
    return { x: middle.x + Math.cos(angle) * distance, y: middle.y - AIM_HEIGHT + HEIGHT, z: middle.z + Math.sin(angle) * distance };
  }));
  const scored = spots.filter((at) => showsBothFighters(at, tracks, clip)).map((at) => ({ at, score: viewScore(at, tracks, clip) }));
  return scored.sort((left, right) => right.score - left.score)[0]?.at ?? null;
}

export class CameraOperator {
  private readonly hand = new Hand(OPERATOR_HAND);
  private readonly at: Point;
  private readonly tracks: readonly FighterTrack[];
  private wanted: Look;
  private look: Look;
  private moving = false;

  constructor(pose: CameraPose, tracks: readonly FighterTrack[]) {
    this.at = pose.at;
    this.tracks = tracks;
    this.look = { yaw: pose.yaw / DEGREES, pitch: pose.pitch / DEGREES };
    this.wanted = this.look;
  }

  tick(timeMs: number): { yaw: number; pitch: number } {
    const view = viewTowards(this.at, betweenFighters(this.tracks, timeMs - LAG_MS));
    const off = Math.hypot(turnBetween(this.look.yaw * DEGREES, view.yaw), view.pitch - this.look.pitch * DEGREES);
    if (off > STARTS_MOVING) this.moving = true;
    if (off < STOPS_MOVING) this.moving = false;
    if (this.moving) this.wanted = { yaw: view.yaw / DEGREES, pitch: view.pitch / DEGREES };
    this.look = this.hand.turn(this.look, this.wanted);
    return { yaw: this.look.yaw * DEGREES, pitch: this.look.pitch * DEGREES };
  }
}
