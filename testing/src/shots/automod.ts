import { AiEndpoints } from "../lib/ai-contract";
import { AiStub } from "../lib/ai-stub";
import { jsonArray, jsonField, jsonObject, jsonString, type HttpRequest } from "../lib/http";
import { AUTOMOD_SUBJECT, LiveChatModes, LiveEndpoints, LiveMatchModes, LiveRuleActions } from "../lib/live-contract";
import { encodeChatLog } from "../lib/minecraft-api";
import { sleep } from "../lib/util";
import { seedPlayers } from "../seed/dataset";
import type { ShotsBackend } from "./backend";

export const AUTOMOD_DELAY_MS = 3 * 60_000;
const AI_PROVIDER = "custom";
const TERM_LIST = "seed-insults";
const FLAGGED_TERM = "worthless";
const SERVER = "survival";
const TICKET_TIMEOUT_MS = 150_000;
const POLL_MS = 3000;

export interface AutomodSuspect {
  uuid: string;
  name: string;
  line: string;
}

function suspect(name: string, line: string): AutomodSuspect {
  const player = seedPlayers().find((candidate) => candidate.name === name);
  if (player === undefined) throw new Error(`the seed has no ${name}`);
  return { uuid: player.uuid, name, line };
}

export const APPLIED_SUSPECT = suspect("KelpKing", `your whole team is ${FLAGGED_TERM}, uninstall the game`);
export const DISMISSED_SUSPECT = suspect("NovaStar", `this ${FLAGGED_TERM} pickaxe broke again`);
const SUSPECTS = [APPLIED_SUSPECT, DISMISSED_SUSPECT] as const;

async function send(backend: ShotsBackend, path: string, request: HttpRequest = {}): Promise<unknown> {
  const result = await backend.request(async () => backend.instance().apiWithCredentials(path, request));
  if (result.status < 200 || result.status >= 300) {
    throw new Error(`${result.method} ${path} answered ${String(result.status)}: ${result.text.slice(0, 300)}`);
  }
  return result.json;
}

async function putLiveSettings(backend: ShotsBackend, path: string, values: object): Promise<void> {
  const current = await send(backend, LiveEndpoints.settings);
  await send(backend, path, { method: "PUT", json: { expectedVersion: jsonField(jsonField(current, "_meta"), "version") ?? 0, ...values } });
}

async function awaitTicket(backend: ShotsBackend, player: AutomodSuspect): Promise<void> {
  const deadline = Date.now() + TICKET_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const tickets = jsonArray(await send(backend, LiveEndpoints.playerTickets(player.uuid)), "tickets");
    if (tickets.some((ticket) => jsonString(ticket, "subject") === AUTOMOD_SUBJECT(player.name))) return;
    await sleep(POLL_MS);
  }
  throw new Error(`live moderation opened no automod ticket for ${player.name}`);
}

export async function seedAutomodTickets(backend: ShotsBackend, at: number): Promise<void> {
  const original = jsonField(await send(backend, LiveEndpoints.settings), "data");
  const escalation = jsonObject(original, "escalation") ?? {};
  const stub = await AiStub.start(backend.project);
  try {
    await send(backend, AiEndpoints.connection(AI_PROVIDER), {
      method: "PUT",
      json: { baseUrl: stub.baseUrl, apiKey: stub.key, model: "stub-clean", liveModel: "stub-violation", activate: true },
    });
    await putLiveSettings(backend, LiveEndpoints.settings, {
      rules: { termLists: [{ id: TERM_LIST, matchMode: LiveMatchModes.wholeWord, action: LiveRuleActions.flag, terms: [FLAGGED_TERM] }], allowTerms: [], regexRules: [] },
      escalation: { ...escalation, enabled: true },
    });
    await putLiveSettings(backend, LiveEndpoints.dataFlow, { chatMode: LiveChatModes.observe });
    await backend.advanceClockTo(at);
    await send(backend, LiveEndpoints.chatLog, {
      method: "POST",
      auth: "api-key",
      protobuf: encodeChatLog(SUSPECTS.map((player) => ({
        uuid: player.uuid, name: player.name, message: player.line, serverName: SERVER, timestamp: at, ruleHits: [`term:${TERM_LIST}`],
      }))),
    });
    for (const player of SUSPECTS) await awaitTicket(backend, player);
    await putLiveSettings(backend, LiveEndpoints.settings, { escalation });
    await send(backend, AiEndpoints.connection(AI_PROVIDER), { method: "DELETE" });
  } finally {
    await AiStub.stop(backend.project);
  }
}
