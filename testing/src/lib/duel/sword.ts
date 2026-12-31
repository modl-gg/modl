import { between, ticksBetween, type Random, type Range } from "./chance";

export const SWORD_RECHARGE_TICKS = 13;
export const REACH = 3;

export interface SwingStyle {
  readonly hesitationTicks: Range;
  readonly rushChance: number;
  readonly criticalChance: number;
  readonly flinchTicks: Range;
}

const RUSHED_TICKS: Range = [1, 3];

export class Sword {
  private readyIn = 0;
  private critical = false;
  private readonly style: SwingStyle;
  private readonly random: Random;

  constructor(style: SwingStyle, random: Random) {
    this.style = style;
    this.random = random;
  }

  get ticksLeft(): number {
    return this.readyIn;
  }

  get wantsCritical(): boolean {
    return this.critical;
  }

  tick(): void {
    if (this.readyIn > 0) this.readyIn--;
  }

  swung(): void {
    const rushed = this.random() < this.style.rushChance;
    const human = rushed ? -between(this.random, RUSHED_TICKS) : between(this.random, this.style.hesitationTicks);
    this.readyIn = Math.round(SWORD_RECHARGE_TICKS + human);
    this.critical = this.random() < this.style.criticalChance;
  }

  sizeUp(): void {
    this.readyIn = Math.max(this.readyIn, ticksBetween(this.random, this.style.hesitationTicks));
  }

  flinch(): void {
    if (this.readyIn > 0) this.readyIn += ticksBetween(this.random, this.style.flinchTicks);
  }

  giveUpCritical(): void {
    this.critical = false;
  }
}
