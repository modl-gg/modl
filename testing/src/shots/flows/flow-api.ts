import { Endpoints } from "../../lib/contract/contract";
import { HttpStatus, jsonField, jsonString, type HttpMethod, type HttpResult } from "../../lib/panel/http";
import { appealCodeIn, encodeLogin } from "../../lib/panel/minecraft-api";
import type { SeedPlayer } from "../../seed/dataset";
import { eventually, type FlowContext } from "./flow-context";
import { findInJson, JSON_OBJECT } from "../json";

const SUCCESSES: readonly number[] = [HttpStatus.ok, HttpStatus.created, HttpStatus.noContent];
const HOMEPAGE_SETTINGS = "/v1/panel/settings/homepage";
const WEEK_MS = 7 * 86_400_000;

export const MANUAL_MUTE_ORDINAL = 1;
export const MANUAL_BAN_ORDINAL = 2;

export async function expectOk(context: FlowContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await context.api(path, method, json);
  if (!SUCCESSES.includes(result.status)) throw new Error(`${method} ${path} answered ${String(result.status)}: ${result.text.slice(0, 200)}`);
  return result;
}

export async function publicStatus(context: FlowContext, path: string): Promise<{ status: number; code: string | null }> {
  const response = await fetch(`${context.backend.baseUrl}${path}`);
  const body: unknown = response.headers.get("content-type")?.includes("json") === true ? await response.json() : null;
  return { status: response.status, code: jsonString(body, "code") };
}

export function settingsVersion(envelope: unknown): unknown {
  return jsonField(jsonField(envelope, "_meta"), "version") ?? 0;
}

export async function editHomepageSettings(context: FlowContext, edit: (settings: Record<string, unknown>) => Record<string, unknown>): Promise<void> {
  const current = (await expectOk(context, "GET", HOMEPAGE_SETTINGS)).json;
  await expectOk(context, "PUT", HOMEPAGE_SETTINGS, {
    expectedVersion: settingsVersion(current),
    settings: edit(JSON_OBJECT.parse(jsonField(current, "data"))),
  });
}

export async function issuePunishment(context: FlowContext, values: object): Promise<string> {
  const created = await context.minecraft("/v1/minecraft/punishments/dynamic", { duration: WEEK_MS, ...values });
  const punishmentId = jsonString(created, "punishmentId");
  if (punishmentId === null) throw new Error(`the punishment answered without an id: ${JSON.stringify(created).slice(0, 200)}`);
  return punishmentId;
}

export async function banToAppeal(context: FlowContext, playerUuid: string, reason: string): Promise<string> {
  const punishmentId = await issuePunishment(context, { targetUuid: playerUuid, issuerName: "Console", type_ordinal: MANUAL_BAN_ORDINAL, reason, console: true });
  await context.minecraft("/v1/minecraft/punishments/acknowledge", { punishmentId, playerUuid, success: true });
  return punishmentId;
}

export async function appealCodeInGame(context: FlowContext, player: SeedPlayer, punishmentId: string): Promise<string> {
  const login = encodeLogin({ uuid: player.uuid, name: player.name });
  return appealCodeIn(await context.minecraftProtobuf(Endpoints.minecraftLoginCheck, login), punishmentId);
}

export async function createRole(context: FlowContext, name: string, permissions: readonly string[]): Promise<void> {
  await expectOk(context, "POST", "/v1/panel/roles", { name, description: "Flow role", permissions });
}

interface StaffListEntry {
  id: string;
  username: string;
  role: string | null;
}

export async function staffMemberWithEmail(context: FlowContext, email: string): Promise<StaffListEntry> {
  const list = await context.api(Endpoints.panelStaff);
  const member = findInJson(list.json, (candidate) => jsonString(candidate, "email") === email && jsonString(candidate, "username") !== null);
  const id = jsonString(member, "id");
  const username = jsonString(member, "username");
  if (id === null || username === null) throw new Error(`the staff list has no member ${email}`);
  return { id, username, role: jsonString(member, "role") };
}

export async function expectTicketClosed(context: FlowContext, id: string, message: string): Promise<string> {
  await eventually(async () => jsonField((await context.api(Endpoints.ticket(id))).json, "locked") === true, message);
  return (await context.api(Endpoints.ticket(id))).text;
}

export async function reportedClipId(context: FlowContext, ticketId: string): Promise<string> {
  const ticket = (await context.api(Endpoints.ticket(ticketId))).json;
  const clipId = jsonString(findInJson(ticket, (candidate) => jsonString(candidate, "kind") === "MEDIA_KIND_VOICE"), "id");
  if (clipId === null) throw new Error("the seeded report has no voice clip");
  return clipId;
}

export async function punishmentType(context: FlowContext, ordinal: number): Promise<unknown> {
  const types = (await expectOk(context, "GET", Endpoints.punishmentTypes)).json;
  return findInJson(types, (candidate) => jsonField(candidate, "ordinal") === ordinal);
}
