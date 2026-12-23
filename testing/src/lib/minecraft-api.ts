import { create, fromBinary, toBinary } from "@bufbuild/protobuf";
import { MediaKind } from "@proto/modl/v1/media_pb";
import { AttachTicketEvidenceRequestSchema } from "@proto/modl/v1/ticket_pb";
import { VoiceClipUploadRequestSchema, VoiceClipUploadResponseSchema } from "@proto/modl/v1/voice_pb";
import type { VoiceClipFixture } from "./voice-clip-fixture";
import {
  PlayerDisconnectRequestSchema,
  PlayerJoinResponseSchema,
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
