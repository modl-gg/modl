import { z } from "zod";

const PUSH_IN_BLOCKS_SINCE = "1.21.9";
const SPRINT_RENUMBERED_SINCE = "1.21.6";
const PUSH_PACKET = "entity_velocity";
const PUSH = z.object({ entityId: z.number(), velocity: z.object({ x: z.number(), y: z.number(), z: z.number() }) });

export interface CombatBot {
  readonly registry: { isNewerOrEqualTo(version: string): boolean };
  readonly entity: { readonly id: number; readonly velocity: { set(x: number, y: number, z: number): unknown } };
  readonly _client: {
    on(event: string, listener: (packet: unknown) => void): unknown;
    write(name: string, params: object): void;
  };
  getControlState(control: "sprint"): boolean;
  setControlState(control: "sprint", state: boolean): void;
}

export class CombatPackets {
  private readonly bot: CombatBot;
  private readonly misreadsPushes: boolean;
  private readonly misnumbersSprint: boolean;

  constructor(bot: CombatBot) {
    this.bot = bot;
    this.misreadsPushes = bot.registry.isNewerOrEqualTo(PUSH_IN_BLOCKS_SINCE);
    this.misnumbersSprint = bot.registry.isNewerOrEqualTo(SPRINT_RENUMBERED_SINCE);
  }

  receivePushes(): void {
    if (!this.misreadsPushes) return;
    this.bot._client.on(PUSH_PACKET, (packet) => {
      const { entityId, velocity } = PUSH.parse(packet);
      if (entityId === this.bot.entity.id) this.bot.entity.velocity.set(velocity.x, velocity.y, velocity.z);
    });
  }

  sprint(sprinting: boolean): void {
    if (this.bot.getControlState("sprint") === sprinting) return;
    this.bot.setControlState("sprint", sprinting);
    if (!this.misnumbersSprint) return;
    this.bot._client.write("entity_action", { entityId: this.bot.entity.id, actionId: sprinting ? "start_sprinting" : "stop_sprinting", jumpBoost: 0 });
  }
}
