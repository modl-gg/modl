import type { Bot } from "mineflayer";
import type { Entity } from "prismarine-entity";
import type { Look, Point } from "../duel/aim";
import type { Body } from "../duel/fighter";
import type { Keys } from "../duel/footwork";
import { CombatPackets } from "./combat-packets";

const FALLING_SPEED = -0.08;
const EYE_HEIGHT = 1.62;
const KEPT_AFTER_SPRINT_HIT = 0.6;

interface MovingEntity {
  readonly onGround: boolean;
  readonly isCollidedHorizontally?: boolean;
}

function pointOf({ x, y, z }: Point): Point {
  return { x, y, z };
}

export class PlayerBody implements Body {
  private readonly bot: Bot;
  private readonly opponentName: string;
  private readonly packets: CombatPackets;
  private opponentAlive = true;

  constructor(bot: Bot, opponentName: string) {
    this.bot = bot;
    this.opponentName = opponentName;
    this.packets = new CombatPackets(bot);
  }

  onTick(listener: () => void): () => void {
    const noticeDeath = (entity: Entity): void => {
      if (entity.username === this.opponentName) this.opponentAlive = false;
    };
    this.bot.on("entityDead", noticeDeath);
    this.bot.on("physicsTick", listener);
    return () => {
      this.bot.off("entityDead", noticeDeath);
      this.bot.off("physicsTick", listener);
      this.packets.sprint(false);
      this.bot.clearControlStates();
    };
  }

  get feet(): Point {
    return pointOf(this.bot.entity.position);
  }

  get eye(): Point {
    const { x, y, z } = this.bot.entity.position;
    return { x, y: y + EYE_HEIGHT, z };
  }

  get look(): Look {
    return { yaw: this.bot.entity.yaw, pitch: this.bot.entity.pitch };
  }

  get onGround(): boolean {
    return this.bot.entity.onGround;
  }

  get falling(): boolean {
    return !this.bot.entity.onGround && this.bot.entity.velocity.y < FALLING_SPEED;
  }

  get health(): number {
    return this.bot.health;
  }

  get bumped(): boolean {
    const entity: MovingEntity = this.bot.entity;
    return entity.isCollidedHorizontally === true;
  }

  private get opponentEntity() {
    return this.opponentAlive ? this.bot.players[this.opponentName]?.entity : undefined;
  }

  opponent(): Point | null {
    const entity = this.opponentEntity;
    return entity === undefined ? null : pointOf(entity.position);
  }

  turn(look: Look): void {
    void this.bot.look(look.yaw, look.pitch, true);
  }

  press(keys: Keys, jump: boolean): void {
    this.bot.setControlState("forward", keys.forward);
    this.bot.setControlState("back", keys.back);
    this.bot.setControlState("left", keys.left);
    this.bot.setControlState("right", keys.right);
    this.packets.sprint(keys.sprint);
    this.bot.setControlState("jump", jump);
  }

  swing(): void {
    this.bot.swingArm("right");
  }

  strike(): void {
    const entity = this.opponentEntity;
    if (entity === undefined) return;
    this.bot.attack(entity);
    if (!this.bot.getControlState("sprint")) return;
    const { velocity } = this.bot.entity;
    velocity.set(velocity.x * KEPT_AFTER_SPRINT_HIT, velocity.y, velocity.z * KEPT_AFTER_SPRINT_HIT);
    this.packets.sprint(false);
  }
}
