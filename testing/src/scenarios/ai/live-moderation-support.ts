import { AiEndpoints } from "../../lib/ai/ai-contract";
import { AI_STUB_PROVIDER, AiStub } from "../../lib/ai/ai-stub";
import { HttpStatus, jsonArray, jsonField, jsonString, type HttpResult } from "../../lib/panel/http";
import { AUTOMOD_SUBJECT, LiveChatModes, LiveEndpoints, LiveMatchModes } from "../../lib/ai/live-contract";
import { offlineUuid, sleep } from "../../lib/util";
import { offerChatAbuse, readAiSettings, restoreAiSettings, type OriginalAiSettings } from "./ai-support";
import type { ScenarioContext } from "../framework/framework";
import { expectOk, ownerSession, send } from "../session-support";

const EPISODE_POLL_MS = 3000;
export const EPISODE_TIMEOUT_MS = 150_000;
export const LIVE_MODEL = "stub-violation";
export const ROOMY_ESCALATION = {
  enabled: true,
  limits: { callsPerHour: 1000, callsPerDay: 10_000, tokensPerDay: 10_000_000, concurrentCalls: 2, playerCooldownSeconds: 0 },
  contextLines: 20,
  contextSeconds: 120,
};

export interface OriginalLive {
  data: unknown;
  ai: OriginalAiSettings | null;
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

export async function readOriginal(t: ScenarioContext, include: { ai: boolean } = { ai: false }): Promise<OriginalLive> {
  await ownerSession(t);
  return { data: jsonField(await liveSettings(t), "data"), ai: include.ai ? await readAiSettings(t) : null };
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
  await expectOk(t, "PUT", AiEndpoints.connection(AI_STUB_PROVIDER), stub.connection({ model: "stub-clean", liveModel: LIVE_MODEL }));
  await offerChatAbuse(t);
}

export async function stopStub(t: ScenarioContext, original: OriginalLive): Promise<void> {
  try {
    await t.step("the live moderation and AI settings are restored", async () => {
      try {
        await restore(t, original);
      } finally {
        if (original.ai !== null) await restoreAiSettings(t, original.ai);
      }
    }, { allowConsoleErrors: true });
  } finally {
    await AiStub.stop(t.env.state.project);
  }
}

export async function automodTicket(t: ScenarioContext, player: string, pollMs = EPISODE_POLL_MS): Promise<string> {
  const id = await findAutomodTicket(t, player, EPISODE_TIMEOUT_MS, pollMs);
  return id ?? t.fail(`no automod ticket was opened for ${player}`);
}

export async function automodTicketNow(t: ScenarioContext, player: string): Promise<string | null> {
  const result = await expectOk(t, "GET", LiveEndpoints.playerTickets(offlineUuid(player)));
  return jsonString(jsonArray(result.json, "tickets").find((candidate) => jsonString(candidate, "subject") === AUTOMOD_SUBJECT(player)), "id");
}

export async function findAutomodTicket(t: ScenarioContext, player: string, timeoutMs: number, pollMs = EPISODE_POLL_MS): Promise<string | null> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const id = await automodTicketNow(t, player);
    if (id !== null) return id;
    await sleep(pollMs);
  }
  return automodTicketNow(t, player);
}

export async function awaitEpisodes(t: ScenarioContext, ticketId: string, count: number, pollMs = EPISODE_POLL_MS): Promise<unknown[]> {
  const deadline = Date.now() + EPISODE_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const episodes = await episodesOf(t, ticketId);
    if (episodes.length >= count) return episodes;
    await sleep(pollMs);
  }
  return t.fail(`ticket ${ticketId} never reached ${String(count)} episodes`);
}

export async function episodesOf(t: ScenarioContext, ticketId: string): Promise<unknown[]> {
  return jsonArray((await expectOk(t, "GET", LiveEndpoints.episodes(ticketId))).json, "episodes");
}
