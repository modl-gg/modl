import { AiEndpoints } from "../lib/ai-contract";
import { AiStub } from "../lib/ai-stub";
import { HttpStatus, jsonArray, jsonField, jsonString, retryAfterSeconds, type HttpMethod, type HttpResult } from "../lib/http";
import { AUTOMOD_SUBJECT, LiveChatModes, LiveEndpoints, LiveMatchModes } from "../lib/live-contract";
import { offlineUuid, sleep } from "../lib/util";
import type { ScenarioContext } from "./framework";
import { ownerSession } from "./support";

const POLL_MS = 1000;
const DEFAULT_RETRY_AFTER_SECONDS = 5;
export const EPISODE_TIMEOUT_MS = 150_000;
export const CHAT_ABUSE = "6";
export const LIVE_MODEL = "stub-violation";
export const ROOMY_ESCALATION = {
  enabled: true,
  limits: { callsPerHour: 1000, callsPerDay: 10_000, tokensPerDay: 10_000_000, concurrentCalls: 2, playerCooldownSeconds: 0 },
  contextLines: 20,
  contextSeconds: 120,
};

export interface OriginalLive {
  data: unknown;
}

export async function send(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await t.instance.api(path, { method, json, timeoutMs: 60_000 });
  if (result.status !== HttpStatus.tooManyRequests) return result;
  await sleep((retryAfterSeconds(result) ?? DEFAULT_RETRY_AFTER_SECONDS) * 1000);
  return t.instance.api(path, { method, json, timeoutMs: 60_000 });
}

export async function expectOk(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await send(t, method, path, json);
  t.require(result.status === HttpStatus.ok || result.status === HttpStatus.noContent,
    `${method} ${path} returned ${result.status}: ${result.text.slice(0, 400)}`);
  return result;
}

export function versionOf(envelope: unknown): number {
  return Number(jsonField(jsonField(envelope, "_meta"), "version") ?? 0);
}

export async function liveSettings(t: ScenarioContext): Promise<unknown> {
  return (await expectOk(t, "GET", LiveEndpoints.settings)).json;
}

export async function putPolicy(t: ScenarioContext, policy: object): Promise<HttpResult> {
  const current = await liveSettings(t);
  return send(t, "PUT", LiveEndpoints.settings, { expectedVersion: versionOf(current), ...policy });
}

export async function setPolicy(t: ScenarioContext, policy: object): Promise<void> {
  const result = await putPolicy(t, policy);
  t.require(result.status === HttpStatus.ok, `saving the live moderation policy returned ${result.status}: ${result.text.slice(0, 400)}`);
}

export async function setChatMode(t: ScenarioContext, chatMode: string): Promise<void> {
  const current = await liveSettings(t);
  await expectOk(t, "PUT", LiveEndpoints.dataFlow, { expectedVersion: versionOf(current), chatMode });
}

export async function readOriginal(t: ScenarioContext): Promise<OriginalLive> {
  await ownerSession(t);
  return { data: jsonField(await liveSettings(t), "data") };
}

export async function restore(t: ScenarioContext, original: OriginalLive): Promise<void> {
  const data = original.data;
  await setPolicy(t, {
    rules: jsonField(data, "rules") ?? {},
    escalation: jsonField(data, "escalation") ?? {},
    outcomes: jsonField(data, "outcomes") ?? {},
    raid: jsonField(data, "raid") ?? {},
  });
  await setChatMode(t, jsonString(data, "chatMode") ?? LiveChatModes.off);
}

export function termList(id: string, action: string, term: string, outcomeTarget?: string): object {
  return { id, matchMode: LiveMatchModes.wholeWord, action, terms: [term], ...(outcomeTarget === undefined ? {} : { outcomeTarget }) };
}

export async function connectStub(t: ScenarioContext, stub: AiStub): Promise<void> {
  await expectOk(t, "PUT", AiEndpoints.connection("custom"), {
    baseUrl: stub.baseUrl,
    apiKey: stub.key,
    model: "stub-clean",
    liveModel: LIVE_MODEL,
    activate: true,
  });
  await offerChatAbuse(t, {});
}

export async function offerChatAbuse(t: ScenarioContext, moderation: object): Promise<void> {
  const current = (await expectOk(t, "GET", AiEndpoints.moderation)).json;
  await expectOk(t, "PATCH", AiEndpoints.moderation, {
    ...moderation,
    expectedVersion: jsonField(current, "version") ?? 0,
    aiPunishmentConfigsUpdate: {
      configs: { [CHAT_ABUSE]: { id: CHAT_ABUSE, name: "Chat Abuse", aiDescription: "Spamming, profanity or abusive language", enabled: true } },
    },
  });
}

export async function stopStub(t: ScenarioContext, original: OriginalLive): Promise<void> {
  try {
    await t.step("the settings are restored", async () => {
      await restore(t, original);
      await send(t, "DELETE", AiEndpoints.connection("custom"));
    }, { allowConsoleErrors: true });
  } finally {
    await AiStub.stop(t.env.state.project);
  }
}

export async function automodTicket(t: ScenarioContext, player: string): Promise<string> {
  const id = await findAutomodTicket(t, player, EPISODE_TIMEOUT_MS);
  return id ?? t.fail(`no automod ticket was opened for ${player}`);
}

export async function findAutomodTicket(t: ScenarioContext, player: string, timeoutMs: number): Promise<string | null> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const result = await expectOk(t, "GET", LiveEndpoints.playerTickets(offlineUuid(player)));
    const ticket = jsonArray(result.json, "tickets").find((candidate) => jsonString(candidate, "subject") === AUTOMOD_SUBJECT(player));
    const id = jsonString(ticket, "id");
    if (id !== null) return id;
    await sleep(POLL_MS * 3);
  }
  return null;
}

export async function awaitEpisodes(t: ScenarioContext, ticketId: string, count: number): Promise<unknown[]> {
  const deadline = Date.now() + EPISODE_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const episodes = await episodesOf(t, ticketId);
    if (episodes.length >= count) return episodes;
    await sleep(POLL_MS * 3);
  }
  return t.fail(`ticket ${ticketId} never reached ${String(count)} episodes`);
}

export async function episodesOf(t: ScenarioContext, ticketId: string): Promise<unknown[]> {
  return jsonArray((await expectOk(t, "GET", LiveEndpoints.episodes(ticketId))).json, "episodes");
}
