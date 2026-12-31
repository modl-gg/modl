import { create, fromBinary, toBinary } from "@bufbuild/protobuf";
import { VoiceSegmentUploadSchema } from "@proto/modl/v1/live_moderation_pb";
import { MediaKind } from "@proto/modl/v1/media_pb";
import { AttachTicketEvidenceRequestSchema } from "@proto/modl/v1/ticket_pb";
import { VoiceClipUploadRequestSchema, VoiceClipUploadResponseSchema, VoicePluginKind } from "@proto/modl/v1/voice_pb";
import type { VoiceClipFixture } from "../voice/voice-clip-fixture";
import {
  ChatLogBatchRequestSchema,
  PlayerDisconnectRequestSchema,
  PlayerJoinResponseSchema,
  PlayerLoginCheckResponseSchema,
  PlayerLoginRequestSchema,
  type PlayerJoinResponse,
} from "@proto/modl/v1/player_pb";

export interface PlayerLogin {
  uuid: string;
  name: string;
  ip?: string;
  skinHash?: string;
  serverName?: string;
}

export function encodeLogin(login: PlayerLogin): Uint8Array {
  return toBinary(PlayerLoginRequestSchema, create(PlayerLoginRequestSchema, {
    minecraftUuid: login.uuid,
    username: login.name,
    ipAddress: login.ip,
    skinHash: login.skinHash,
    serverName: login.serverName,
  }));
}

export function encodeDisconnect(uuid: string, sessionStartedAt: bigint | undefined): Uint8Array {
  return toBinary(PlayerDisconnectRequestSchema, create(PlayerDisconnectRequestSchema, {
    minecraftUuid: uuid,
    sessionStartedAt,
  }));
}

export function decodeJoin(body: Uint8Array): PlayerJoinResponse {
  return fromBinary(PlayerJoinResponseSchema, body);
}

export function appealCodeIn(loginCheck: Uint8Array, punishmentId: string): string {
  const waiting = fromBinary(PlayerLoginCheckResponseSchema, loginCheck).appealCodes.find((code) => code.punishmentId === punishmentId);
  if (waiting === undefined) throw new Error(`the login check carries no appeal code for ${punishmentId}`);
  return waiting.code;
}

export interface ChatLogLine {
  uuid: string;
  name: string;
  message: string;
  serverName: string;
  timestamp: number;
  ruleHits: readonly string[];
}

export function encodeChatLog(lines: readonly ChatLogLine[]): Uint8Array {
  return toBinary(ChatLogBatchRequestSchema, create(ChatLogBatchRequestSchema, {
    entries: lines.map((line) => ({
      uuid: line.uuid,
      username: line.name,
      message: line.message,
      server: line.serverName,
      timestamp: BigInt(line.timestamp),
      ruleHits: [...line.ruleHits],
    })),
  }));
}

export interface VoiceClipUploadTarget {
  clipId: string;
  uploadUrl: string;
  headers: Readonly<Record<string, string>>;
}

export function encodeVoiceClipUpload(clip: VoiceClipFixture, serverName: string): Uint8Array {
  return toBinary(VoiceClipUploadRequestSchema, create(VoiceClipUploadRequestSchema, {
    targetUuid: clip.manifest.targetUuid,
    sizeBytes: BigInt(clip.bytes.length),
    durationMs: clip.manifest.durationMs,
    trackCount: clip.manifest.tracks.length,
    mcVersion: clip.manifest.mcVersion,
    serverName,
    reason: clip.manifest.reason,
    voicePlugin: clip.manifest.voicePlugin,
  }));
}

export function decodeVoiceClipUpload(bytes: Uint8Array): VoiceClipUploadTarget {
  const response = fromBinary(VoiceClipUploadResponseSchema, bytes);
  return { clipId: response.clipId, uploadUrl: response.uploadUrl, headers: response.headers };
}

export function encodeVoiceEvidence(clipId: string): Uint8Array {
  return toBinary(AttachTicketEvidenceRequestSchema, create(AttachTicketEvidenceRequestSchema, {
    media: [{ kind: MediaKind.VOICE, id: clipId }],
  }));
}

const SEGMENT_MS = 2000;

export function encodeVoiceSegment(speakerUuid: string, serverName: string, oggOpus: Uint8Array): Uint8Array {
  return toBinary(VoiceSegmentUploadSchema, create(VoiceSegmentUploadSchema, {
    speakerUuid,
    serverName,
    startedAtMs: BigInt(Date.now() - SEGMENT_MS),
    durationMs: SEGMENT_MS,
    oggOpus,
    spans: [{ startMs: 0, endMs: SEGMENT_MS }],
    voicePlugin: { kind: VoicePluginKind.SIMPLE_VOICE_CHAT, version: "harness" },
    mcVersion: "harness",
  }));
}
