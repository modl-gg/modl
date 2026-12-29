import type { TestBot } from "../../lib/bot/bot";
import {
  ConsoleCommands,
  Endpoints,
  MEDIA_KIND_VOICE,
  PlayerNotices,
  VoiceClipLines,
} from "../../lib/contract/contract";
import { HttpStatus, jsonArray, jsonField, jsonString } from "../../lib/panel/http";
import type { TopologyName } from "../../lib/environment/state";
import { voiceEvidenceChange, voiceSettingsVersion } from "../../lib/voice/voice-evidence-settings";
import { becomes, type VoiceClient } from "../../lib/voice/client";
import type { VoiceSampleName } from "../../lib/voice/samples";
import type { ScenarioContext } from "../framework/framework";
import { expectOk } from "../session-support";

export const VOICE_EVIDENCE_TOPOLOGIES: readonly TopologyName[] = ["standalone", "network", "remote"];

const SETTINGS_PICKUP_MS = 60_000;
const NETWORK_JOIN_SERVER = "lobby";
const NOTICE_TIMEOUT_MS = 15_000;
const CLIP_TIMEOUT_MS = 90_000;
const CLIP_POLL_MS = 500;
const TELEPORT_TIMEOUT_MS = 15_000;
const EXEMPTION_ANSWER_MS = 20_000;
const SPEECH_FRAMES = 150;
export const HEARD_TIMEOUT_MS = 5000;

export interface VoiceEvidenceChoice {
  bufferEveryone: boolean;
  windowSeconds: number;
  clipSeconds: number;
  memoryShareMb: number;
  conversation: boolean;
}

export const DEFAULT_EVIDENCE: VoiceEvidenceChoice = {
  bufferEveryone: true,
  windowSeconds: 120,
  clipSeconds: 60,
  memoryShareMb: 32,
  conversation: true,
};

export interface Speaker {
  bot: TestBot;
  voice: VoiceClient;
}

export interface CapturedTrack {
  role: string;
  speakerUuid: string;
}

async function voiceSettings(t: ScenarioContext): Promise<unknown> {
  await t.instance.ensureOwnerSession();
  return (await expectOk(t, "GET", Endpoints.voiceChatSettings)).json;
}

export async function saveVoiceEvidence(t: ScenarioContext, enabled: boolean, values: object = {}): Promise<void> {
  await expectOk(t, "PUT", Endpoints.voiceChatDataFlow, voiceEvidenceChange(await voiceSettings(t), enabled, values));
}

export async function setVoiceEvidence(t: ScenarioContext, enabled: boolean, choice: VoiceEvidenceChoice = DEFAULT_EVIDENCE): Promise<void> {
  await saveVoiceEvidence(t, enabled, {
    bufferEveryone: choice.bufferEveryone,
    windowSeconds: choice.windowSeconds,
    contextSpeakers: choice.conversation ? "VOICE_CONTEXT_POLICY_TARGET_AND_CONVERSATION" : "VOICE_CONTEXT_POLICY_TARGET_ONLY",
  });
  if (enabled) {
    await expectOk(t, "PUT", Endpoints.voiceChatSettings, {
      expectedVersion: voiceSettingsVersion(await voiceSettings(t)),
      memoryShareMb: choice.memoryShareMb,
      clipSeconds: choice.clipSeconds,
    });
  }
  await voiceFeatureReaches(t, "voiceEvidenceActive", enabled);
}

export async function connectedServerFeatures(t: ScenarioContext): Promise<unknown[]> {
  const result = await t.instance.apiWithCredentials(Endpoints.connectedServers);
  t.require(result.status === HttpStatus.ok, `the connected servers list answered ${String(result.status)}`);
  return jsonArray(result.json, "servers").filter((server) => jsonString(server, "role") !== "SERVER_ROLE_CORE" || !isProxyTopology(t));
}

export function playServer(t: ScenarioContext): string {
  return isProxyTopology(t) ? NETWORK_JOIN_SERVER : t.coreServer;
}

export function isProxyTopology(t: ScenarioContext): boolean {
  return t.env.state.topology === "network" || t.env.state.topology === "network-bungee";
}

export async function voiceFeatureReaches(t: ScenarioContext, feature: "voiceEvidenceActive" | "liveVoiceActive", enabled: boolean): Promise<void> {
  const deadline = Date.now() + SETTINGS_PICKUP_MS;
  let servers: unknown[] = [];
  while (Date.now() < deadline) {
    servers = await connectedServerFeatures(t);
    const voiceStates = servers.map((server) => jsonField(jsonField(jsonField(server, "features"), "voice"), feature) === true);
    if (voiceStates.length > 0 && voiceStates.every((active) => active === enabled)) return;
    await t.sleep(1000);
  }
  t.fail(`${feature} did not turn ${enabled ? "on" : "off"} on every server: ${JSON.stringify(servers)}`);
}

export async function joinSpeaker(t: ScenarioContext, prefix: string): Promise<Speaker> {
  const bot = await t.bot(t.playerName(prefix));
  const since = bot.lastSeq;
  const voice = await t.voice(bot);
  await bot.awaitMessage(PlayerNotices.voiceProcessingNotice, NOTICE_TIMEOUT_MS, since);
  return { bot, voice };
}

export async function bringTo(t: ScenarioContext, meetingPoint: TestBot, ...bots: TestBot[]): Promise<void> {
  const console = t.env.console(playServer(t));
  for (const bot of bots) await bot.teleportedBy(async () => console.rcon(`tp ${bot.username} ${meetingPoint.username}`), TELEPORT_TIMEOUT_MS);
}

export async function speakTo(t: ScenarioContext, speaker: Speaker, listener: Speaker, sample: VoiceSampleName = "pangram"): Promise<void> {
  await bringTo(t, speaker.bot, listener.bot);
  const since = Date.now();
  await speaker.voice.speak(sample, SPEECH_FRAMES);
  t.check(`${listener.bot.username} heard ${speaker.bot.username}`,
    await becomes(() => listener.voice.heardFrom(speaker.voice.uuid, since).length > 0, HEARD_TIMEOUT_MS));
}

export async function bufferState(t: ScenarioContext, player: string): Promise<string> {
  const result = await t.consoleExpect(ConsoleCommands.voiceClipStatus(player), VoiceClipLines.state(player));
  return result.matched ?? "";
}

export async function speakBuffered(t: ScenarioContext, speaker: Speaker, frames: number): Promise<void> {
  const buffered = VoiceClipLines.buffered(speaker.bot.username);
  const deadline = Date.now() + EXEMPTION_ANSWER_MS;
  let state = "";
  while (!buffered.test(state) && Date.now() < deadline) {
    await speaker.voice.speak("pangram", frames);
    state = await bufferState(t, speaker.bot.username);
  }
  t.expectMatch(`${speaker.bot.username} is buffered once the panel answered that they are not exempt`, state, buffered);
  await speaker.voice.speak("pangram", frames);
}

export async function teleportAway(t: ScenarioContext, bot: TestBot): Promise<void> {
  const console = t.env.console(playServer(t));
  const { position } = bot.status();
  t.require(position !== null, `${bot.username} has no position yet, so it cannot be moved away at its own height`);
  const height = Math.ceil(position.y);
  await bot.teleportedBy(async () => console.rcon(`tp ${bot.username} 2000 ${String(height)} 2000`), TELEPORT_TIMEOUT_MS);
}

function voiceMediaIn(value: unknown, found: unknown[] = []): unknown[] {
  if (Array.isArray(value)) {
    for (const entry of value) voiceMediaIn(entry, found);
    return found;
  }
  if (typeof value !== "object" || value === null) return found;
  if (jsonString(value, "kind") === MEDIA_KIND_VOICE) found.push(value);
  for (const key of Object.keys(value)) voiceMediaIn(jsonField(value, key), found);
  return found;
}

export async function ticketVoiceClipIdsNow(t: ScenarioContext, ticketId: string): Promise<string[]> {
  const result = await t.instance.apiWithCredentials(Endpoints.ticket(ticketId));
  t.require(result.status === HttpStatus.ok, `reading ticket ${ticketId} answered ${String(result.status)}`);
  return [...new Set(voiceMediaIn(result.json).flatMap((media) => {
    const id = jsonString(media, "id");
    return id === null ? [] : [id];
  }))];
}

export async function ticketVoiceClipIds(t: ScenarioContext, ticketId: string, expected: number, timeoutMs = CLIP_TIMEOUT_MS): Promise<string[]> {
  const deadline = Date.now() + timeoutMs;
  let ids: string[] = [];
  while (Date.now() < deadline) {
    ids = await ticketVoiceClipIdsNow(t, ticketId);
    if (ids.length >= expected) return ids;
    await t.sleep(CLIP_POLL_MS);
  }
  return ids;
}

export async function clipTracks(t: ScenarioContext, clipId: string): Promise<CapturedTrack[]> {
  const result = await t.instance.apiWithCredentials(Endpoints.voiceClip(clipId));
  t.require(result.status === HttpStatus.ok, `reading voice clip ${clipId} answered ${String(result.status)}`);
  t.evidence(`voice clip ${clipId}`, result.json);
  return jsonArray(result.json, "tracks").map((track) => ({
    role: jsonString(track, "role") ?? "",
    speakerUuid: jsonString(track, "speakerUuid") ?? "",
  }));
}

export async function clipServer(t: ScenarioContext, clipId: string): Promise<string> {
  const result = await t.instance.apiWithCredentials(Endpoints.voiceClip(clipId));
  t.require(result.status === HttpStatus.ok, `reading voice clip ${clipId} answered ${String(result.status)}`);
  return jsonString(result.json, "serverName") ?? "";
}

export async function setExempt(t: ScenarioContext, uuid: string, exempt: boolean): Promise<void> {
  const result = await t.instance.apiWithCredentials(Endpoints.playerVoiceExempt(uuid), {
    method: "PUT",
    json: { exempt, reason: "harness voice evidence" },
  });
  t.require(result.status === HttpStatus.ok, `setting the voice exemption answered ${String(result.status)}: ${result.text}`);
}
