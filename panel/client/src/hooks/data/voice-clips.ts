import { create, toJson } from '@bufbuild/protobuf';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { MediaAccessKind, type MediaAccessEntry } from '@proto/modl/v1/media_panel_pb.ts';
import { VoiceCaptureReason, VoicePluginKind, VoiceTrackRole } from '@proto/modl/v1/voice_pb.ts';
import {
  DeleteVoiceClipRequestSchema,
  PreserveVoiceClipRequestSchema,
  SharedVoiceClipResponseSchema,
  VoiceClipResponseSchema,
  type VoiceClipResponse,
  type VoiceTrackSummary,
} from '@proto/modl/v1/voice_panel_pb.ts';
import { apiFetch } from '@/lib/api';
import { protoFetchOrNull, protoHttpErrorOf, protoSend } from '@/lib/proto-fetch';
import { toNum } from '@/lib/proto-ui';
import { readStream } from '@/replay-viewer/format/readStream';
import { VOICE_ARCHIVE_LIMITS, VoiceArchiveError } from '@/components/voice/voice-archive';
import { epochOf } from './media-shares';
import { PANEL_TICKETS_QUERY_ROOT } from './ticket-query-keys';
import { mediaStatusOf, type MediaStatusId } from './media-status';

export type VoiceTrackRoleId = 'target' | 'reporter' | 'context';
export type VoiceClipStatusId = MediaStatusId;
export type VoiceReasonId = 'report' | 'staff' | 'liveFlag';
export type MediaAccessKindId = 'play' | 'download' | 'transcript';

export interface VoiceTrackInfo {
  readonly index: number;
  readonly speakerUuid: string;
  readonly speakerName: string;
  readonly role: VoiceTrackRoleId;
  readonly speechMs: number;
}

export interface VoiceAccessEntry {
  readonly staffName: string;
  readonly access: MediaAccessKindId;
  readonly accessedAt: number | null;
}

export interface VoiceClipProvenanceInfo {
  readonly sha256: string;
  readonly uploaderServer: string;
  readonly uploaderKeyName: string;
  readonly fullTrustUpload: boolean;
  readonly reason: VoiceReasonId;
  readonly requesterName: string | null;
  readonly voicePlugin: string;
}

export interface VoiceClip {
  readonly id: string;
  readonly targetUuid: string;
  readonly targetName: string;
  readonly serverName: string;
  readonly createdAt: number | null;
  readonly durationMs: number;
  readonly fileSize: number;
  readonly status: VoiceClipStatusId;
  readonly tracks: readonly VoiceTrackInfo[];
  readonly provenance: VoiceClipProvenanceInfo | null;
  readonly preserved: { readonly by: string; readonly reason: string; readonly at: number | null } | null;
  readonly minimizedAt: number | null;
  readonly access: readonly VoiceAccessEntry[];
}

export interface SharedVoiceClip {
  readonly targetName: string;
  readonly serverName: string;
  readonly createdAt: number | null;
  readonly durationMs: number;
  readonly fileUrl: string;
}

const PANEL_VOICE_CLIPS_PATH = '/v1/panel/voice-clips';
const PANEL_VOICE_CLIP_FILES_KEY = 'voice-clip-files';
const PUBLIC_SHARED_VOICE_CLIPS_PATH = '/v1/public/voice-clips/shared';
const HTTP_NOT_FOUND = 404;

const ROLES: Readonly<Record<VoiceTrackRole, VoiceTrackRoleId>> = {
  [VoiceTrackRole.UNSPECIFIED]: 'context',
  [VoiceTrackRole.TARGET]: 'target',
  [VoiceTrackRole.REPORTER]: 'reporter',
  [VoiceTrackRole.CONTEXT]: 'context',
};

const REASONS: Readonly<Record<VoiceCaptureReason, VoiceReasonId>> = {
  [VoiceCaptureReason.UNSPECIFIED]: 'report',
  [VoiceCaptureReason.REPORT]: 'report',
  [VoiceCaptureReason.STAFF]: 'staff',
  [VoiceCaptureReason.LIVE_FLAG]: 'liveFlag',
};

const ACCESS_KINDS: Readonly<Record<MediaAccessKind, MediaAccessKindId>> = {
  [MediaAccessKind.UNSPECIFIED]: 'play',
  [MediaAccessKind.PLAY]: 'play',
  [MediaAccessKind.DOWNLOAD]: 'download',
  [MediaAccessKind.TRANSCRIPT]: 'transcript',
};

const PLUGIN_NAMES: Readonly<Record<VoicePluginKind, string>> = {
  [VoicePluginKind.UNSPECIFIED]: '',
  [VoicePluginKind.SIMPLE_VOICE_CHAT]: 'Simple Voice Chat',
  [VoicePluginKind.PLASMO_VOICE]: 'Plasmo Voice',
};

function trackOf(track: VoiceTrackSummary): VoiceTrackInfo {
  return { index: track.index, speakerUuid: track.speakerUuid, speakerName: track.speakerName, role: ROLES[track.role], speechMs: track.speechMs };
}

function accessOf(entry: MediaAccessEntry): VoiceAccessEntry {
  return { staffName: entry.staffName, access: ACCESS_KINDS[entry.access], accessedAt: epochOf(entry.accessedAt) };
}

function clipOf(clip: VoiceClipResponse): VoiceClip {
  const provenance = clip.provenance;
  const plugin = provenance?.voicePlugin;
  return {
    id: clip.clipId,
    targetUuid: clip.targetUuid,
    targetName: clip.targetName,
    serverName: clip.serverName,
    createdAt: epochOf(clip.createdAt),
    durationMs: clip.durationMs,
    fileSize: toNum(clip.fileSize),
    status: mediaStatusOf(clip.status),
    tracks: clip.tracks.map(trackOf),
    provenance: provenance === undefined ? null : {
      sha256: provenance.sha256,
      uploaderServer: provenance.uploaderServer,
      uploaderKeyName: provenance.uploaderKeyName,
      fullTrustUpload: provenance.fullTrustUpload,
      reason: REASONS[provenance.reason],
      requesterName: provenance.requesterName ?? null,
      voicePlugin: plugin === undefined ? '' : [PLUGIN_NAMES[plugin.kind], plugin.version].filter((part) => part !== '').join(' '),
    },
    preserved: clip.preserved === undefined ? null : {
      by: clip.preserved.preservedBy,
      reason: clip.preserved.reason,
      at: epochOf(clip.preserved.preservedAt),
    },
    minimizedAt: epochOf(clip.minimizedAt),
    access: clip.access.map(accessOf),
  };
}

function clipPath(clipId: string): string {
  return `${PANEL_VOICE_CLIPS_PATH}/${encodeURIComponent(clipId)}`;
}

export function voiceClipQueryKey(clipId: string) {
  return [PANEL_VOICE_CLIPS_PATH, clipId] as const;
}

export function useVoiceClip(clipId: string) {
  return useQuery({
    queryKey: voiceClipQueryKey(clipId),
    queryFn: async (): Promise<VoiceClip | null> => {
      const clip = await protoFetchOrNull(VoiceClipResponseSchema, clipPath(clipId));
      return clip === null ? null : clipOf(clip);
    },
    retry: false,
    refetchOnWindowFocus: false,
  });
}

async function readArchive(response: Response): Promise<Uint8Array<ArrayBuffer>> {
  if (!response.ok) throw await protoHttpErrorOf(response);
  const body = response.body;
  if (body === null) throw new VoiceArchiveError('truncated');
  return readStream(body, VOICE_ARCHIVE_LIMITS.maxCompressedBytes, () => new VoiceArchiveError('tooLarge'));
}

export async function fetchVoiceClipFile(clipId: string, download: boolean, signal?: AbortSignal): Promise<Uint8Array<ArrayBuffer>> {
  const query = download ? '?download=true' : '';
  return readArchive(await apiFetch(`${clipPath(clipId)}/file${query}`, { rateLimitFeedback: 'caller', ...(signal === undefined ? {} : { signal }) }));
}

export async function fetchSharedVoiceClipFile(fileUrl: string, signal?: AbortSignal): Promise<Uint8Array<ArrayBuffer>> {
  return readArchive(await fetch(fileUrl, { credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error', ...(signal === undefined ? {} : { signal }) }));
}

export function voiceClipFileQueryKey(clipId: string) {
  return [PANEL_VOICE_CLIP_FILES_KEY, clipId] as const;
}

export function useVoiceClipArchive(clipId: string, enabled: boolean) {
  return useQuery({
    queryKey: voiceClipFileQueryKey(clipId),
    queryFn: async ({ signal }) => fetchVoiceClipFile(clipId, false, signal),
    enabled,
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: Infinity,
    gcTime: 0,
  });
}

export function useSharedVoiceClip(token: string) {
  return useQuery({
    queryKey: [PUBLIC_SHARED_VOICE_CLIPS_PATH, token],
    queryFn: async (): Promise<SharedVoiceClip | null> => {
      const shared = await protoFetchOrNull(SharedVoiceClipResponseSchema, `${PUBLIC_SHARED_VOICE_CLIPS_PATH}/${encodeURIComponent(token)}`);
      if (shared === null) return null;
      return {
        targetName: shared.targetName,
        serverName: shared.serverName,
        createdAt: epochOf(shared.createdAt),
        durationMs: shared.durationMs,
        fileUrl: shared.fileUrl,
      };
    },
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: Infinity,
  });
}

export function useSharedVoiceClipArchive(fileUrl: string | null) {
  return useQuery({
    queryKey: [PUBLIC_SHARED_VOICE_CLIPS_PATH, 'file', fileUrl],
    queryFn: async ({ signal }) => fetchSharedVoiceClipFile(fileUrl ?? '', signal),
    enabled: fileUrl !== null,
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: Infinity,
    gcTime: 0,
  });
}

function useClipMutation<Input>(clipId: string, send: (input: Input) => Promise<unknown>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: send,
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: voiceClipQueryKey(clipId) });
    },
  });
}

export function usePreserveVoiceClip(clipId: string) {
  return useClipMutation(clipId, async (reason: string) => protoSend(
    'POST',
    `${clipPath(clipId)}/preserve`,
    PreserveVoiceClipRequestSchema,
    create(PreserveVoiceClipRequestSchema, { reason }),
    VoiceClipResponseSchema,
  ));
}

export function useReleaseVoiceClip(clipId: string) {
  return useClipMutation(clipId, async (reason: string) => protoSend(
    'DELETE',
    `${clipPath(clipId)}/preserve`,
    PreserveVoiceClipRequestSchema,
    create(PreserveVoiceClipRequestSchema, { reason }),
    VoiceClipResponseSchema,
  ));
}

export function useDeleteVoiceClip(clipId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (reason: string) => {
      const response = await apiFetch(clipPath(clipId), {
        method: 'DELETE',
        body: toJson(DeleteVoiceClipRequestSchema, create(DeleteVoiceClipRequestSchema, { reason })),
      });
      if (!response.ok && response.status !== HTTP_NOT_FOUND) throw await protoHttpErrorOf(response);
    },
    onSettled: () => {
      queryClient.removeQueries({ queryKey: voiceClipFileQueryKey(clipId) });
      void queryClient.invalidateQueries({ queryKey: voiceClipQueryKey(clipId) });
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
    },
  });
}
