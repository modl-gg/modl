import { AiEndpoints } from "../../lib/ai/ai-contract";
import { changeAiModeration, CHAT_ABUSE_OFFERED, restoreAiModeration, type SettingsRequest } from "../../lib/ai/ai-moderation-settings";
import { AI_STUB_PROVIDER } from "../../lib/ai/ai-stub";
import type { TestBot } from "../../lib/bot/bot";
import { Endpoints, REPORT_TICKET_ID } from "../../lib/contract/contract";
import { HttpStatus, jsonArray, jsonField, jsonString } from "../../lib/panel/http";
import { escapeRegExp, sleep } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";
import { expectOk, send } from "../session-support";

export const ROOMY_AI_LIMITS = { callsPerHour: 1000, callsPerDay: 10_000, reportsPerReporterPerHour: 50, concurrentCalls: 2, maxOutputTokens: 4096 };
const CHAT_CAPTURE_MS = 1500;
const CHAT_DELIVERY_MS = 5000;
const CHAT_CAPTURE_GRACE_MS = 300;
const TICKET_MESSAGE_MS = 20_000;
const POLL_MS = 1000;
const CONNECTION_REMOVED: readonly number[] = [HttpStatus.ok, HttpStatus.noContent, HttpStatus.notFound];

export interface OriginalAiSettings {
  activeProvider: string;
  limits: unknown;
  moderation: unknown;
}

function checkedRequest(t: ScenarioContext): SettingsRequest {
  return async (method, path, json) => expectOk(t, method, path, json);
}

export async function aiSettings(t: ScenarioContext): Promise<unknown> {
  return (await expectOk(t, "GET", AiEndpoints.settings)).json;
}

export function stubConnection(settings: unknown): unknown {
  return jsonArray(settings, "connections").find((connection) => jsonString(connection, "provider") === AI_STUB_PROVIDER);
}

export async function readAiSettings(t: ScenarioContext): Promise<OriginalAiSettings> {
  const settings = await aiSettings(t);
  t.require(stubConnection(settings) === undefined,
    "this scenario needs an instance without a custom AI connection: its key is write-only, so the connection could not be put back");
  const moderation = (await expectOk(t, "GET", AiEndpoints.moderation)).json;
  return { activeProvider: jsonString(settings, "activeProvider") ?? "", limits: jsonField(settings, "limits"), moderation };
}

export async function restoreAiSettings(t: ScenarioContext, original: OriginalAiSettings): Promise<void> {
  const removed = await send(t, "DELETE", AiEndpoints.connection(AI_STUB_PROVIDER));
  t.require(CONNECTION_REMOVED.includes(removed.status), `removing the stub connection returned ${removed.status}: ${removed.text.slice(0, 400)}`);
  await setAiLimits(t, original.limits);
  await expectOk(t, "PUT", AiEndpoints.settings, { activeProvider: original.activeProvider });
  await restoreAiModeration(checkedRequest(t), original.moderation);
}

export async function setAiLimits(t: ScenarioContext, limits: unknown): Promise<void> {
  const expectedVersion = jsonField(await aiSettings(t), "limitsVersion") ?? 0;
  await expectOk(t, "PUT", AiEndpoints.settings, { limitsUpdate: { expectedVersion, limits } });
}

export async function setModeration(t: ScenarioContext, values: object): Promise<void> {
  await changeAiModeration(checkedRequest(t), values);
}

export async function offerChatAbuse(t: ScenarioContext, values: object = {}): Promise<void> {
  await setModeration(t, { ...values, aiPunishmentConfigsUpdate: CHAT_ABUSE_OFFERED });
}

export async function enableAutomation(t: ScenarioContext): Promise<void> {
  await offerChatAbuse(t, { enableAIReview: true, enableAutomatedActions: true });
}

export async function fileChatReport(target: TestBot, reporter: TestBot, line: string): Promise<string> {
  target.chat(line);
  await sleep(CHAT_CAPTURE_MS);
  return reportChatOf(target, reporter);
}

export async function fileChatReportOnceHeard(target: TestBot, reporter: TestBot, line: string): Promise<string> {
  const since = reporter.lastSeq;
  target.chat(line);
  await reporter.awaitMessage(new RegExp(escapeRegExp(line)), CHAT_DELIVERY_MS, since);
  await sleep(CHAT_CAPTURE_GRACE_MS);
  return reportChatOf(target, reporter);
}

async function reportChatOf(target: TestBot, reporter: TestBot): Promise<string> {
  const command = `/chatreport ${target.username}`;
  const replies = (await reporter.commandReply(command, REPORT_TICKET_ID, TICKET_MESSAGE_MS)).map((message) => message.text);
  const ticketId = replies.map((text) => REPORT_TICKET_ID.exec(text)?.[1]).find((id) => id !== undefined);
  if (ticketId === undefined) throw new Error(`${command} answered ${reporter.username} without a ticket id: ${replies.join(" | ")}`);
  return ticketId;
}

export async function ticketOf(t: ScenarioContext, ticketId: string): Promise<unknown> {
  return (await expectOk(t, "GET", Endpoints.ticket(ticketId))).json;
}

export async function ticketWithAnalysis(t: ScenarioContext, ticketId: string, timeoutMs: number, pollMs = POLL_MS): Promise<unknown> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const ticket = await ticketOf(t, ticketId);
    if (jsonString(jsonField(ticket, "aiAnalysis"), "analysis")) return ticket;
    await sleep(pollMs);
  }
  return null;
}
