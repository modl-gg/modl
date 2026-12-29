import type { TestBot } from "../lib/bot/bot";
import { PlayerCommands } from "../lib/contract/contract";
import { HttpStatus, retryAfterSeconds, type HttpMethod, type HttpResult } from "../lib/panel/http";
import type { Profile, SessionOutcome } from "../lib/panel/instance";
import { normalizeUuid, offlineUuid, sleep } from "../lib/util";
import type { ScenarioContext } from "./framework/framework";

const DEFAULT_RETRY_AFTER_SECONDS = 5;
const REQUEST_TIMEOUT_MS = 60_000;

export async function send(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown, timeoutMs = REQUEST_TIMEOUT_MS): Promise<HttpResult> {
  const result = await t.instance.api(path, { method, json, timeoutMs });
  if (result.status !== HttpStatus.tooManyRequests) return result;
  const waitSeconds = retryAfterSeconds(result) ?? DEFAULT_RETRY_AFTER_SECONDS;
  t.evidence("rate limited", { method, path, waitSeconds });
  await sleep(waitSeconds * 1000);
  return t.instance.api(path, { method, json, timeoutMs });
}

export async function expectOk(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown, timeoutMs = REQUEST_TIMEOUT_MS): Promise<HttpResult> {
  const result = await send(t, method, path, json, timeoutMs);
  t.require(result.status === HttpStatus.ok || result.status === HttpStatus.noContent,
    `${method} ${path} returned ${result.status}: ${result.text.slice(0, 400)}`);
  return result;
}

export async function ownerSession(t: ScenarioContext): Promise<SessionOutcome> {
  const outcome = await t.instance.ensureOwnerSession();
  t.evidence("owner session", { path: outcome.path, email: outcome.profile.email, role: outcome.profile.role });
  t.check("owner session belongs to the owner email", outcome.profile.email.toLowerCase() === t.instance.ownerEmail.toLowerCase(), outcome.profile);
  return outcome;
}

export function isLinkedTo(profile: Profile | null, player: string): boolean {
  return profile !== null && normalizeUuid(profile.minecraftUuid) === normalizeUuid(offlineUuid(player));
}

export const LINK_ANSWER = /account/i;

export async function linkOwnerAccount(t: ScenarioContext, bot: TestBot): Promise<Profile> {
  const link = await t.instance.createMinecraftLinkCode();
  t.evidence("link code", { command: link.command, expiresInSeconds: link.expiresInSeconds });
  const replies = await bot.commandReply(PlayerCommands.link(link.code), LINK_ANSWER, 30_000);
  t.evidence("/modl link replies", replies.map((message) => message.text));
  const profile = await t.instance.profile();
  t.require(profile !== null && isLinkedTo(profile, bot.username), `the owner profile is not linked to ${bot.username} after /modl link (profile: ${JSON.stringify(profile)})`);
  return profile;
}
