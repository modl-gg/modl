import { between, ticksBetween, type Random, type Range } from "./chance";

export interface Keys {
  readonly forward: boolean;
  readonly back: boolean;
  readonly left: boolean;
  readonly right: boolean;
  readonly sprint: boolean;
}

export const NO_KEYS: Keys = { forward: false, back: false, left: false, right: false, sprint: false };

export interface FootworkStyle {
  readonly strikeDistance: number;
  readonly waitDistance: number;
  readonly stepInTicks: number;
  readonly strafeTicks: Range;
  readonly restChance: number;
  readonly stepOutChance: number;
  readonly stepOutTicks: Range;
}

export type Side = "left" | "right";

export interface Footing {
  readonly distance: number;
  readonly swingIn: number;
  readonly landedHit: boolean;
  readonly staggered: boolean;
  readonly towardsMiddle: Side | null;
  readonly roomBehind: boolean;
}

type Drive = "forward" | "back" | "none";

const SHORTEST_PRESS_TICKS = 3;
const TOO_CLOSE = 1;
const CHASE_DISTANCE = 5.5;
const SPRINT_DISTANCE = 2.7;
const SPRINT_RELEASE_TICKS: Range = [3, 6];
const REST_TICKS: Range = [3, 9];

export class Footwork {
  private drive: Drive = "none";
  private driveHeld = SHORTEST_PRESS_TICKS;
  private side: Side | null = null;
  private sideLeft = 0;
  private stepOutLeft = 0;
  private sprintPause = 0;
  private readonly style: FootworkStyle;
  private readonly random: Random;

  constructor(style: FootworkStyle, random: Random) {
    this.style = style;
    this.random = random;
  }

  step(footing: Footing): Keys {
    if (footing.landedHit) this.afterHit();
    if (this.sprintPause > 0) this.sprintPause--;
    if (footing.staggered) this.letGo();
    else this.chooseDrive(this.wantedDrive(footing));
    this.chooseSide(footing);
    const forward = this.drive === "forward";
    return {
      forward,
      back: this.drive === "back",
      left: this.side === "left",
      right: this.side === "right",
      sprint: forward && this.sprintPause === 0 && footing.distance > SPRINT_DISTANCE,
    };
  }

  private letGo(): void {
    this.drive = "none";
    this.driveHeld = SHORTEST_PRESS_TICKS;
    this.stepOutLeft = 0;
  }

  private afterHit(): void {
    this.sprintPause = ticksBetween(this.random, SPRINT_RELEASE_TICKS);
    if (this.random() < this.style.stepOutChance) this.stepOutLeft = ticksBetween(this.random, this.style.stepOutTicks);
  }

  private wantedDrive({ distance, swingIn, roomBehind }: Footing): Drive {
    if (this.stepOutLeft > 0) {
      this.stepOutLeft--;
      if (roomBehind && distance < this.style.waitDistance + TOO_CLOSE) return "back";
      this.stepOutLeft = 0;
    }
    const wanted = swingIn <= this.style.stepInTicks ? this.style.strikeDistance : this.style.waitDistance;
    if (distance > wanted) return "forward";
    return distance < wanted - TOO_CLOSE && roomBehind ? "back" : "none";
  }

  private chooseDrive(wanted: Drive): void {
    this.driveHeld++;
    if (wanted === this.drive || this.driveHeld < SHORTEST_PRESS_TICKS) return;
    this.drive = wanted;
    this.driveHeld = 0;
  }

  private chooseSide({ distance, towardsMiddle }: Footing): void {
    if (distance > CHASE_DISTANCE) {
      this.side = null;
      this.sideLeft = 0;
      return;
    }
    if (this.sideLeft > 0) {
      this.sideLeft--;
      return;
    }
    if (this.side !== null && this.random() < this.style.restChance) {
      this.side = null;
      this.sideLeft = ticksBetween(this.random, REST_TICKS);
      return;
    }
    this.side = towardsMiddle ?? this.freshSide();
    this.sideLeft = ticksBetween(this.random, this.style.strafeTicks);
  }

  private freshSide(): Side {
    if (this.side === null) return between(this.random, [-1, 1]) < 0 ? "left" : "right";
    return this.side === "left" ? "right" : "left";
  }
}
