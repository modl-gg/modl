import type { TestBot } from "../../lib/bot/bot";
import type { Point } from "../../lib/duel/aim";
import type { Random } from "../../lib/duel/chance";
import { Fighter } from "../../lib/duel/fighter";
import type { DuelStyle } from "../../lib/duel/style";
import type { Environment } from "../../lib/environment/environment";
import { sleep } from "../../lib/util";
import { captureReplayOf } from "../../video/scripts/replay-world";

const MIDDLE: Point = { x: 37.5, y: 64, z: -17.5 };
const HALF_GAP = 3.75;
const WEAPON = "minecraft:iron_sword";
const SETTLE_MS = 2500;
const TALK: readonly (readonly [string, string])[] = [
  ["ready?", "yea go"],
  ["best of 3", "ok ur on"],
  ["swords only", "k"],
  ["rematch", "sure lol"],
];
const TYPING_MS = 1600;
const LONGEST_DUEL_MS = 40_000;
const AFTERMATH_MS = 2500;
const POLL_MS = 50;

export interface Duelist {
  readonly bot: TestBot;
  readonly style: DuelStyle;
}

export interface DuelResult {
  readonly replayId: string;
  readonly winner: string;
}

async function ready(environment: Environment, server: string, bot: TestBot, side: 1 | -1): Promise<void> {
  if (bot.status().health === 0) {
    bot.respawn();
    await sleep(SETTLE_MS);
  }
  const serverConsole = environment.console(server);
  const { username } = bot;
  await serverConsole.run(`tp ${username} ${String(MIDDLE.x + side * HALF_GAP)} ${String(MIDDLE.y)} ${String(MIDDLE.z)} ${String(side * 90)} 0`);
  await serverConsole.run(`effect give ${username} minecraft:instant_health 1 5 true`);
  await serverConsole.run(`clear ${username}`);
  await serverConsole.run(`item replace entity ${username} weapon.mainhand with ${WEAPON}`);
}

async function talk(asks: TestBot, answers: TestBot, random: Random): Promise<void> {
  const [question, answer] = TALK[Math.floor(random() * TALK.length)] ?? ["ready?", "go"];
  asks.chat(question);
  await sleep(TYPING_MS * (1 + random()));
  answers.chat(answer);
  await sleep(TYPING_MS / 2);
}

function startFighting({ bot, style }: Duelist, opponent: TestBot, random: Random): () => void {
  const body = bot.bodyFacing(opponent.username);
  const fighter = new Fighter(body, MIDDLE, style, random);
  return body.onTick(() => {
    if (body.health > 0) fighter.tick();
  });
}

export async function duel(environment: Environment, server: string, duelists: readonly [Duelist, Duelist], random: Random): Promise<DuelResult | null> {
  await environment.console(server).run("kill @e[type=item]");
  const [first, second] = duelists;
  await ready(environment, server, first.bot, -1);
  await ready(environment, server, second.bot, 1);
  await sleep(SETTLE_MS);
  await talk(second.bot, first.bot, random);
  const stops = [startFighting(first, second.bot, random), startFighting(second, first.bot, random)];
  try {
    const deadline = Date.now() + LONGEST_DUEL_MS;
    while (Date.now() < deadline && duelists.every(({ bot }) => (bot.status().health ?? 0) > 0)) await sleep(POLL_MS);
    await sleep(AFTERMATH_MS);
  } finally {
    for (const stop of stops) stop();
  }
  const [survivor, ...others] = duelists.filter(({ bot }) => (bot.status().health ?? 0) > 0);
  if (survivor === undefined || others.length > 0) return null;
  const winner = survivor.bot.username;
  return { replayId: await captureReplayOf(environment, server, winner), winner };
}
