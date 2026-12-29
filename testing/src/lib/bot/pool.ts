import { botVersion, lineOf } from "../server/lines";
import type { Logger } from "../log";
import { settings } from "../settings";
import { entryGamePort, type EnvironmentState } from "../environment/state";
import { TestBot, type BotStatus, type BotTarget } from "./bot";

const PLAYER_NAME = /^[A-Za-z0-9_]{3,16}$/;

export function entryTarget(state: EnvironmentState): BotTarget {
  return {
    host: "127.0.0.1",
    port: entryGamePort(state),
    version: botVersion(lineOf(state.options)),
    joinTimeoutMs: settings().botJoinTimeoutMs,
  };
}

type BotFactory = (username: string, target: BotTarget, logger: Logger) => TestBot;

interface PoolEntry {
  readonly bot: TestBot;
  joining: Promise<TestBot> | null;
}

export class BotPool {
  private readonly entries = new Map<string, PoolEntry>();
  private readonly target: () => BotTarget;
  private readonly logger: Logger;
  private readonly createBot: BotFactory;

  constructor(target: () => BotTarget, logger: Logger, createBot: BotFactory = (username, botTarget, botLogger) => new TestBot(username, botTarget, botLogger)) {
    this.target = target;
    this.logger = logger;
    this.createBot = createBot;
  }

  create(username: string): TestBot {
    if (!PLAYER_NAME.test(username)) throw new Error(`invalid player name '${username}' (3-16 of A-Z, a-z, 0-9, _)`);
    return this.createBot(username, this.target(), this.logger);
  }

  async join(username: string): Promise<TestBot> {
    const existing = this.entries.get(username);
    if (existing?.joining) return existing.joining;
    if (existing?.bot.connected) return existing.bot;
    const entry: PoolEntry = { bot: this.create(username), joining: null };
    this.entries.set(username, entry);
    const joining = this.finishJoin(username, entry);
    entry.joining = joining;
    return joining;
  }

  private async finishJoin(username: string, entry: PoolEntry): Promise<TestBot> {
    try {
      await entry.bot.join();
      return entry.bot;
    } catch (error) {
      if (this.entries.get(username) === entry) this.entries.delete(username);
      throw error;
    } finally {
      entry.joining = null;
    }
  }

  get(username: string): TestBot | undefined {
    const entry = this.entries.get(username);
    return entry?.joining === null ? entry.bot : undefined;
  }

  require(username?: string): TestBot {
    const joined = this.list();
    if (username) {
      const bot = this.get(username);
      if (!bot) throw new Error(`no bot named ${username}; known: ${joined.map((known) => known.username).join(", ") || "none"}`);
      return bot;
    }
    const connected = joined.filter((bot) => bot.connected);
    const [only, ...others] = connected;
    if (only && others.length === 0) return only;
    throw new Error(connected.length === 0 ? "no bots connected" : `several bots connected (${connected.map((bot) => bot.username).join(", ")}); name one`);
  }

  list(): TestBot[] {
    return [...this.entries.values()].filter((entry) => entry.joining === null).map((entry) => entry.bot);
  }

  statuses(): BotStatus[] {
    return this.list().map((bot) => bot.status());
  }

  quit(username: string): boolean {
    const entry = this.entries.get(username);
    if (!entry) return false;
    this.entries.delete(username);
    entry.bot.quit();
    return true;
  }

  quitAll(): void {
    const entries = [...this.entries.values()];
    this.entries.clear();
    for (const entry of entries) entry.bot.quit();
  }
}
