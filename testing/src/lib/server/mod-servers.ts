import { botsNeedVia, botVersionFor } from "./bot-versions";
import type { ServerConsole } from "../console/console";
import { compareReleases } from "./mod-targets";
import { answersNoon, confirmsTeleport, DAY_TIMELINE_QUERY, DAYTIME_QUERY, MODERN_WORLD_RULES, NOON, type TimeOfDayQuery } from "./paper";

const FIRST_SNAKE_CASE_RULES = "1.21.11";
const FIRST_DAY_TIMELINE_MAJOR = 26;
const CAMEL_CASE_WORLD_RULES: readonly string[] = ["gamerule doDaylightCycle false", "gamerule doWeatherCycle false", NOON, "weather clear"];

export class VanillaTraits {
  readonly minecraft: string;

  constructor(minecraft: string) {
    this.minecraft = minecraft;
  }

  get hasDayTimeline(): boolean {
    return Number(this.minecraft.split(".")[0]) >= FIRST_DAY_TIMELINE_MAJOR;
  }

  get botsNeedVia(): boolean {
    return botsNeedVia(this.minecraft);
  }

  get botVersion(): string {
    return botVersionFor(this.minecraft);
  }

  worldRules(): readonly string[] {
    return compareReleases(this.minecraft, FIRST_SNAKE_CASE_RULES) >= 0 ? MODERN_WORLD_RULES : CAMEL_CASE_WORLD_RULES;
  }

  private get timeOfDay(): TimeOfDayQuery {
    return this.hasDayTimeline ? DAY_TIMELINE_QUERY : DAYTIME_QUERY;
  }

  async readTimeOfDay(serverConsole: ServerConsole): Promise<string> {
    return serverConsole.rcon(this.timeOfDay.command);
  }

  answersNoon(timeOfDay: string): boolean {
    return answersNoon(timeOfDay);
  }

  confirmsTeleport(reply: string): boolean {
    return confirmsTeleport(reply);
  }
}

export interface OneShotStart {
  exitCode: number;
  output: string;
}

export function modReloadRefusal(software: string): string {
  return `${software} has no plugin reload (/reload reloads only data packs), so modl only restarts with the server`;
}
