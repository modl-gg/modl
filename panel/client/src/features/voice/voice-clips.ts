import { create, toJson } from '@bufbuild/protobuf';
import { queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { MediaAccessKind, type MediaAccessEntry } from '@proto/modl/v1/media_panel_pb.ts';
import { VoiceCaptureReason, VoicePluginKind, VoiceTrackRole } from '@proto/modl/v1/voice_pb.ts';
import {
  TranscribeVoiceClipRequestSchema,
  TranscriptStatus,
  VoiceTranscriptResponseSchema,
  type VoiceTranscriptResponse,
  type VoiceTranscriptSegment,
} from '@proto/modl/v1/transcription_pb.ts';
import {
  DeleteVoiceClipRequestSchema,
  PreserveVoiceClipRequestSchema,
  SharedVoiceClipResponseSchema,
  SubmitVoiceClipLabelsRequestSchema,
  VoiceClipLabelSchema,
  VoiceClipResponseSchema,
  VoiceClipVerdict,
  type RecordedVoiceClipLabel,
  type VoiceClipResponse,
  type VoiceTrackSummary,
} from '@proto/modl/v1/voice_panel_pb.ts';
import { apiFetch } from '@/api/api-fetch';
import { httpErrorOf } from '@/api/http-error';
import { protoFetchOrNull, protoSend } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';
import { readStream } from '@/lib/read-stream';
import { awaitsUpload, PROCESSING_POLL_MS } from '@/features/media/pending-media';
import { VOICE_ARCHIVE_LIMITS, VoiceArchiveError } from '@/features/voice/audio/voice-archive';
import { sharedVoiceClipFileQuery, voiceClipFileQuery, voiceClipFilesQueryKey } from '@/features/voice/audio/voice-clip-file';
import { epochOf } from '@/features/media/media-shares';
import { PANEL_TICKETS_QUERY_ROOT } from '@/features/ticket/ticket-query-keys';
import { mediaStatusOf, type MediaStatusId } from '@/features/media/media-status';
import {
  PANEL_VOICE_CLIPS_PATH,
  VoiceClipChangedError,
  reloadingChangedClip,
  voiceClipQueryKey,
  type VoiceClipRevision,
} from './voice-clip-revision';

export type VoiceTrackRoleId = 'target' | 'reporter' | 'context';
export type VoiceClipStatusId = MediaStatusId;
export type VoiceReasonId = 'report' | 'staff' | 'liveFlag';
export type MediaAccessKindId = 'play' | 'download' | 'transcript';
export type TranscriptStatusId = 'notRequested' | 'queued' | 'running' | 'done' | 'failed' | 'skipped';
export type VoiceVerdictId = 'abusive' | 'clean' | 'unsure';

export const VOICE_VERDICTS: readonly VoiceVerdictId[] = ['abusive', 'clean', 'unsure'];

export interface VoiceTrackLabel {
  readonly trackIndex: number;
  readonly verdict: VoiceVerdictId;
  readonly notes: string;
}

export interface VoiceTrackInfo {
  readonly index: number;
  readonly speakerUuid: string;
  readonly speakerName: string;
  readonly role: VoiceTrackRoleId;
  readonly speechMs: number;
}

export interface VoiceTranscriptLine {
  readonly trackIndex: number;
  readonly segmentIndex: number;
  readonly lineKey: string;
  readonly startMs: number;
  readonly endMs: number;
  readonly text: string;
  readonly faint: boolean;
}

export interface VoiceTranscriptTrackInfo {
  readonly trackIndex: number;
  readonly status: TranscriptStatusId;
  readonly fullTrack: boolean;
}

export interface VoiceClipTranscript {
  readonly revision: string;
  readonly tracks: readonly VoiceTranscriptTrackInfo[];
  readonly lines: readonly VoiceTranscriptLine[];
  readonly transcriptionAvailable: boolean;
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

export interface VoiceClip extends VoiceClipRevision {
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
  readonly labels: readonly VoiceTrackLabel[];
}

export interface SharedVoiceClip {
  readonly targetName: string;
  readonly serverName: string;
  readonly createdAt: number | null;
  readonly durationMs: number;
  readonly fileUrl: string;
  readonly transcript: readonly VoiceTranscriptLine[];
}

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

const TRANSCRIPT_STATUSES: Readonly<Record<TranscriptStatus, TranscriptStatusId>> = {
  [TranscriptStatus.UNSPECIFIED]: 'notRequested',
  [TranscriptStatus.NOT_REQUESTED]: 'notRequested',
  [TranscriptStatus.QUEUED]: 'queued',
  [TranscriptStatus.RUNNING]: 'running',
  [TranscriptStatus.DONE]: 'done',
  [TranscriptStatus.FAILED]: 'failed',
  [TranscriptStatus.SKIPPED]: 'skipped',
};

const VERDICTS: Readonly<Record<VoiceClipVerdict, VoiceVerdictId | null>> = {
  [VoiceClipVerdict.UNSPECIFIED]: null,
  [VoiceClipVerdict.ABUSIVE]: 'abusive',
  [VoiceClipVerdict.CLEAN]: 'clean',
  [VoiceClipVerdict.UNSURE]: 'unsure',
};

const VERDICT_VALUES: Readonly<Record<VoiceVerdictId, VoiceClipVerdict>> = {
  abusive: VoiceClipVerdict.ABUSIVE,
  clean: VoiceClipVerdict.CLEAN,
  unsure: VoiceClipVerdict.UNSURE,
};

const TRANSCRIPT_POLL_MS = 5_000;

const PLUGIN_NAMES: Readonly<Record<VoicePluginKind, string>> = {
  [VoicePluginKind.UNSPECIFIED]: '',
  [VoicePluginKind.SIMPLE_VOICE_CHAT]: 'Simple Voice Chat',
  [VoicePluginKind.PLASMO_VOICE]: 'Plasmo Voice',
};

function trackOf(track: VoiceTrackSummary): VoiceTrackInfo {
  return {
    index: track.index,
    speakerUuid: track.speakerUuid,
    speakerName: track.speakerName,
    role: ROLES[track.role],
    speechMs: track.speechMs,
  };
}

function labelsOf(labels: readonly RecordedVoiceClipLabel[]): VoiceTrackLabel[] {
  return labels.flatMap((label) => {
    const verdict = VERDICTS[label.verdict];
    return verdict === null ? [] : [{ trackIndex: label.trackIndex, verdict, notes: label.notes }];
  });
}

function accessOf(entry: MediaAccessEntry): VoiceAccessEntry {
  return { staffName: entry.staffName, access: ACCESS_KINDS[entry.access], accessedAt: epochOf(entry.accessedAt) };
}

function clipOf(clip: VoiceClipResponse): VoiceClip {
  const provenance = clip.provenance;
  const plugin = provenance?.voicePlugin;
  return {
    id: clip.clipId,
    revision: clip.revision,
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
    labels: labelsOf(clip.labels),
  };
}

function clipPath(clipId: string): string {
  return `${PANEL_VOICE_CLIPS_PATH}/${encodeURIComponent(clipId)}`;
}

function linesOf(segments: readonly VoiceTranscriptSegment[]): VoiceTranscriptLine[] {
  return segments
    .map((segment) => ({
      trackIndex: segment.trackIndex,
      segmentIndex: segment.segmentIndex,
      lineKey: segment.lineKey,
      startMs: segment.startMs,
      endMs: segment.endMs,
      text: segment.text,
      faint: segment.lowConfidence || segment.modelTranscript,
    }))
    .sort((left, right) => left.startMs - right.startMs || left.trackIndex - right.trackIndex || left.segmentIndex - right.segmentIndex);
}

function transcriptOf(response: VoiceTranscriptResponse): VoiceClipTranscript {
  return {
    revision: response.revision,
    tracks: response.tracks.map((track) => ({
      trackIndex: track.trackIndex,
      status: TRANSCRIPT_STATUSES[track.status],
      fullTrack: track.fullTrack,
    })),
    lines: linesOf(response.segments),
    transcriptionAvailable: response.transcriptionAvailable,
  };
}

function transcriptPending(transcript: VoiceClipTranscript | null | undefined): boolean {
  return transcript?.tracks.some((track) => track.status === 'queued' || track.status === 'running') ?? false;
}

function voiceTranscriptQueryKey({ id, revision }: VoiceClipRevision) {
  return [...voiceClipQueryKey(id), 'transcript', revision] as const;
}

async function fetchVoiceTranscript({ id, revision }: VoiceClipRevision): Promise<VoiceClipTranscript | null> {
  const response = await protoFetchOrNull(VoiceTranscriptResponseSchema, `${clipPath(id)}/transcript`);
  if (response === null) return null;
  if (response.revision !== revision) throw new VoiceClipChangedError();
  return transcriptOf(response);
}

export function voiceTranscriptQuery(clip: VoiceClipRevision) {
  return queryOptions({
    queryKey: voiceTranscriptQueryKey(clip),
    queryFn: async ({ client }) => reloadingChangedClip(client, clip.id, async () => fetchVoiceTranscript(clip)),
    retry: false,
    refetchOnWindowFocus: false,
    refetchInterval: (query) => (transcriptPending(query.state.data) ? TRANSCRIPT_POLL_MS : false),
  });
}

function revisionOf(clip: VoiceClip | null | undefined): VoiceClipRevision {
  return clip ?? { id: '', revision: '' };
}

export function useVoiceTranscript(clip: VoiceClip | null | undefined) {
  return useQuery({ ...voiceTranscriptQuery(revisionOf(clip)), enabled: clip?.status === 'complete' });
}

export function useTranscribeVoiceClip(clipId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (allTracks: boolean) => transcriptOf(await protoSend(
      'POST',
      `${clipPath(clipId)}/transcribe`,
      TranscribeVoiceClipRequestSchema,
      create(TranscribeVoiceClipRequestSchema, { allTracks }),
      VoiceTranscriptResponseSchema,
    )),
    onSuccess: (transcript) => {
      queryClient.setQueryData(voiceTranscriptQueryKey({ id: clipId, revision: transcript.revision }), transcript);
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: voiceClipQueryKey(clipId), exact: true });
    },
  });
}

function awaitsClipFile(clip: VoiceClip | null | undefined): boolean {
  return clip !== null && clip !== undefined && awaitsUpload({ status: clip.status, capturedAt: clip.createdAt }, Date.now());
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
    refetchInterval: (query) => (awaitsClipFile(query.state.data) ? PROCESSING_POLL_MS : false),
  });
}

async function readArchive(response: Response): Promise<Uint8Array<ArrayBuffer>> {
  if (!response.ok) throw await httpErrorOf(response);
  const body = response.body;
  if (body === null) throw new VoiceArchiveError('truncated');
  return readStream(body, VOICE_ARCHIVE_LIMITS.maxCompressedBytes, () => new VoiceArchiveError('tooLarge'));
}

export async function fetchVoiceClipFile(clip: VoiceClipRevision, download: boolean, signal?: AbortSignal): Promise<Uint8Array<ArrayBuffer>> {
  const query = new URLSearchParams({ revision: clip.revision, download: String(download) }).toString();
  return readArchive(await apiFetch(`${clipPath(clip.id)}/file?${query}`, { rateLimitFeedback: 'caller', ...(signal === undefined ? {} : { signal }) }));
}

export async function fetchSharedVoiceClipFile(fileUrl: string, signal?: AbortSignal): Promise<Uint8Array<ArrayBuffer>> {
  return readArchive(await fetch(fileUrl, { credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error', ...(signal === undefined ? {} : { signal }) }));
}

export function useVoiceClipArchive(clip: VoiceClip | null | undefined) {
  const wanted = revisionOf(clip);
  return useQuery({
    ...voiceClipFileQuery(wanted.id, wanted.revision, async ({ client, signal }) => reloadingChangedClip(client, wanted.id,
      async () => fetchVoiceClipFile(wanted, false, signal))),
    enabled: clip?.status === 'complete',
  });
}

export function useVoiceClipDownload(clip: VoiceClip) {
  const client = useQueryClient();
  return async () => reloadingChangedClip(client, clip.id, async () => fetchVoiceClipFile(clip, true));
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
        transcript: linesOf(shared.transcript),
      };
    },
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: Infinity,
  });
}

export function useSharedVoiceClipArchive(fileUrl: string) {
  return useQuery(sharedVoiceClipFileQuery(fileUrl, async ({ signal }) => fetchSharedVoiceClipFile(fileUrl, signal)));
}

function useClipMutation<Input>(clipId: string, send: (input: Input) => Promise<unknown>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: send,
    onSettled: async () => queryClient.invalidateQueries({ queryKey: voiceClipQueryKey(clipId) }),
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

interface VoiceClipLabelSubmission {
  readonly revision: string;
  readonly labels: readonly VoiceTrackLabel[];
}

export function useLabelVoiceClip(clipId: string) {
  return useClipMutation(clipId, async ({ revision, labels }: VoiceClipLabelSubmission) => protoSend(
    'POST',
    `${clipPath(clipId)}/label`,
    SubmitVoiceClipLabelsRequestSchema,
    create(SubmitVoiceClipLabelsRequestSchema, {
      revision,
      labels: labels.map((label) => create(VoiceClipLabelSchema, {
        trackIndex: label.trackIndex,
        verdict: VERDICT_VALUES[label.verdict],
        notes: label.notes,
      })),
    }),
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
      if (!response.ok && response.status !== HTTP_NOT_FOUND) throw await httpErrorOf(response);
    },
    onSettled: () => {
      queryClient.removeQueries({ queryKey: voiceClipFilesQueryKey(clipId) });
      void queryClient.invalidateQueries({ queryKey: voiceClipQueryKey(clipId) });
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
    },
  });
}
