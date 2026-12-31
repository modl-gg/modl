import { Hand, hitDistance, lookAt, lookError, type Look, type Point } from "./aim";
import { Drift, ticksBetween, type Random } from "./chance";
import { Footwork, NO_KEYS, type Keys, type Side } from "./footwork";
import { REACH, Sword } from "./sword";
import type { DuelStyle } from "./style";

export interface Body {
  readonly feet: Point;
  readonly eye: Point;
  readonly look: Look;
  readonly onGround: boolean;
  readonly falling: boolean;
  readonly bumped: boolean;
  readonly health: number;
  opponent(): Point | null;
  turn(look: Look): void;
  press(keys: Keys, jump: boolean): void;
  swing(): void;
  strike(): void;
}

const GLIMPSE_TICKS = 4;
const TRUST_IN_LEAD = 0.8;
const REACH_MISJUDGED = 0.25;
const SWING_ERROR = 0.24;
const LEASH = 2.8;
const LONGEST_LEASH = 5;
const CRITICAL_JUMP_TICKS = 6;
const CRITICAL_RANGE = 3.7;
const HOP_DISTANCE = 6;
const CLOSING_IN = 3.4;
const BROKEN_OFF = 4.4;
const CORPSE_HEIGHT = 0.2;

export class Fighter {
  private readonly body: Body;
  private readonly middle: Point;
  private readonly style: DuelStyle;
  private readonly random: Random;
  private readonly hand: Hand;
  private readonly feet: Footwork;
  private readonly sword: Sword;
  private readonly sideDrift: Drift;
  private readonly heightDrift: Drift;
  private readonly seen: Point[] = [];
  private startsIn: number;
  private apart = true;
  private landedHit = false;
  private lastHealth: number;
  private staggerLeft = 0;
  private jumpedForCritical = false;

  constructor(body: Body, middle: Point, style: DuelStyle, random: Random) {
    this.body = body;
    this.middle = middle;
    this.style = style;
    this.random = random;
    this.hand = new Hand(style.hand);
    this.feet = new Footwork(style.feet, random);
    this.sword = new Sword(style.sword, random);
    this.sideDrift = new Drift(style.aimDrift, random);
    this.heightDrift = new Drift(style.aimDrift, random);
    this.startsIn = style.startTicks;
    this.lastHealth = body.health;
  }

  tick(): void {
    const opponent = this.body.opponent();
    this.remember(opponent);
    const believed = this.believedOpponent();
    if (believed === null) return;
    const wanted = this.wantedLook(believed, opponent === null ? CORPSE_HEIGHT : this.style.aimHeight);
    this.body.turn(this.hand.turn(this.body.look, wanted));
    if (this.startsIn > 0) this.startsIn--;
    if (opponent === null || this.startsIn > 0) {
      this.body.press(NO_KEYS, false);
      return;
    }
    this.sword.tick();
    this.feelHit();
    this.move(believed);
    this.attack(believed, opponent, wanted);
  }

  private feelHit(): void {
    if (this.staggerLeft > 0) this.staggerLeft--;
    if (this.body.health < this.lastHealth) {
      this.staggerLeft = ticksBetween(this.random, this.style.staggerTicks);
      this.sword.flinch();
    }
    this.lastHealth = this.body.health;
  }

  private remember(opponent: Point | null): void {
    if (opponent !== null) this.seen.push(opponent);
    else if (this.seen.length > 1) this.seen.shift();
    if (this.seen.length > this.style.reactionTicks + GLIMPSE_TICKS + 1) this.seen.shift();
  }

  private believedOpponent(): Point | null {
    const latest = this.seen[Math.max(0, this.seen.length - 1 - this.style.reactionTicks)];
    const earlier = this.seen[Math.max(0, this.seen.length - 1 - this.style.reactionTicks - GLIMPSE_TICKS)];
    if (latest === undefined || earlier === undefined) return null;
    const lead = (this.style.reactionTicks / GLIMPSE_TICKS) * TRUST_IN_LEAD;
    return { x: latest.x + (latest.x - earlier.x) * lead, y: latest.y, z: latest.z + (latest.z - earlier.z) * lead };
  }

  private wantedLook(believed: Point, height: number): Look {
    const eye = this.body.eye;
    const { yaw } = lookAt(eye, believed);
    const aside = this.sideDrift.step();
    return lookAt(eye, {
      x: believed.x + Math.cos(yaw) * aside,
      y: believed.y + height + this.heightDrift.step(),
      z: believed.z - Math.sin(yaw) * aside,
    });
  }

  private move(believed: Point): void {
    const distance = flatDistance(this.body.feet, believed);
    const keys = this.feet.step({
      distance,
      swingIn: this.sword.ticksLeft,
      landedHit: this.landedHit,
      staggered: this.staggerLeft > 0,
      towardsMiddle: this.sideTowardsMiddle(),
      roomBehind: this.roomBehind(),
    });
    this.landedHit = false;
    if (this.apart && distance < CLOSING_IN) this.sword.sizeUp();
    this.apart = distance > (this.apart ? CLOSING_IN : BROKEN_OFF);
    const jumpsForCritical = this.startsCriticalJump(distance);
    const climbs = this.body.bumped && (keys.forward || keys.back);
    const hops = keys.sprint && distance > HOP_DISTANCE && this.random() < this.style.hopChance;
    this.body.press(this.jumpedForCritical ? { ...keys, sprint: false } : keys, this.body.onGround && (jumpsForCritical || climbs || hops));
  }

  private startsCriticalJump(distance: number): boolean {
    if (!this.sword.wantsCritical || this.sword.ticksLeft > CRITICAL_JUMP_TICKS) return false;
    if (this.jumpedForCritical) {
      if (this.body.onGround && this.sword.ticksLeft === 0) this.forgetCritical();
      return false;
    }
    if (!this.body.onGround || distance > CRITICAL_RANGE) return false;
    this.jumpedForCritical = true;
    return true;
  }

  private attack(believed: Point, opponent: Point, wanted: Look): void {
    if (this.sword.ticksLeft > 0 || (this.jumpedForCritical && !this.body.falling)) return;
    const { eye, look } = this.body;
    const expected = hitDistance(eye, lookAt(eye, { ...believed, y: believed.y + this.style.aimHeight }), believed);
    if (expected === null || expected > REACH + REACH_MISJUDGED || lookError(look, wanted) > SWING_ERROR) return;
    const distance = hitDistance(eye, look, opponent);
    if (distance !== null && distance <= REACH) {
      this.landedHit = true;
      this.body.strike();
    } else {
      this.body.swing();
    }
    this.jumpedForCritical = false;
    this.sword.swung();
  }

  private forgetCritical(): void {
    this.jumpedForCritical = false;
    this.sword.giveUpCritical();
  }

  private sideTowardsMiddle(): Side | null {
    const { feet, look } = this.body;
    if (flatDistance(feet, this.middle) < LEASH) return null;
    const right = (this.middle.x - feet.x) * Math.cos(look.yaw) - (this.middle.z - feet.z) * Math.sin(look.yaw);
    return right > 0 ? "right" : "left";
  }

  private roomBehind(): boolean {
    const { feet, look } = this.body;
    const behind = { x: feet.x + Math.sin(look.yaw), y: feet.y, z: feet.z + Math.cos(look.yaw) };
    const distance = flatDistance(behind, this.middle);
    return distance < LONGEST_LEASH || distance < flatDistance(feet, this.middle);
  }
}

function flatDistance(from: Point, to: Point): number {
  return Math.hypot(to.x - from.x, to.z - from.z);
}
