import { z } from "zod";
import { TestBot, type BotTarget } from "../../lib/bot/bot";
import { BotPool } from "../../lib/bot/pool";
import { requestSignal } from "../../lib/cancellation";
import type { Logger } from "../../lib/log";

const LOOKUP_TIMEOUT_MS = 15_000;
const LOOPBACK = "127.0.0.1";
const ACCOUNT = z.object({ id: z.string(), name: z.string() });
const PROFILE = z.object({ properties: z.array(z.object({ name: z.string(), value: z.string(), signature: z.string() })) });

async function mojang<T>(url: string, schema: z.ZodType<T>): Promise<T> {
  const response = await fetch(url, { signal: requestSignal(LOOKUP_TIMEOUT_MS) });
  if (!response.ok) throw new Error(`${url} answered HTTP ${String(response.status)}`);
  return schema.parse(await response.json());
}

async function forwardedIdentity(name: string): Promise<string> {
  const { id } = await mojang(`https://api.mojang.com/users/profiles/minecraft/${encodeURIComponent(name)}`, ACCOUNT);
  const { properties } = await mojang(`https://sessionserver.mojang.com/session/minecraft/profile/${id}?unsigned=false`, PROFILE);
  return ["localhost", LOOPBACK, id, JSON.stringify(properties)].join("\0");
}

export async function mojangIdentities(names: readonly string[]): Promise<ReadonlyMap<string, string>> {
  return new Map(await Promise.all(names.map(async (name) => [name, await forwardedIdentity(name)] as const)));
}

export function realPlayers(identities: ReadonlyMap<string, string>, target: BotTarget, logger: Logger): BotPool {
  return new BotPool(() => target, logger, (username, base, botLogger) => {
    const forwardedAs = identities.get(username);
    if (forwardedAs === undefined) throw new Error(`no Mojang identity was looked up for ${username}`);
    return new TestBot(username, { ...base, forwardedAs, staysDead: true }, botLogger);
  });
}
