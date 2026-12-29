import { useQuery } from '@tanstack/react-query';
import { PlayerVoiceLogsResponseSchema, type PlayerVoiceLog } from '@proto/modl/v1/live_moderation_panel_pb.ts';
import { VoiceLogKind } from '@proto/modl/v1/live_moderation_pb.ts';
import { protoFetch } from '@/api/proto-fetch';
import { epochOf } from '@/features/media/media-shares';

export type PlayerVoiceLogEntry =
  | { readonly kind: 'transcript'; readonly id: string; readonly startedAt: number | null; readonly serverName: string; readonly text: string; readonly clipId: string | null }
  | { readonly kind: 'openMicrophone'; readonly id: string; readonly startedAt: number | null; readonly serverName: string; readonly minutes: number };

const MINUTE_MS = 60_000;

function minutesOf(startedAt: number | null, endedAt: number | null): number {
  if (startedAt === null || endedAt === null) return 1;
  return Math.max(1, Math.round((endedAt - startedAt) / MINUTE_MS));
}

function entryOf(log: PlayerVoiceLog): PlayerVoiceLogEntry[] {
  const common = { id: log.id, startedAt: epochOf(log.startedAt), serverName: log.serverName };
  switch (log.kind) {
    case VoiceLogKind.TRANSCRIPT:
      return [{ ...common, kind: 'transcript', text: log.text ?? '', clipId: log.clipId ?? null }];
    case VoiceLogKind.DISRUPTIVE:
      return [{ ...common, kind: 'openMicrophone', minutes: minutesOf(common.startedAt, epochOf(log.endedAt)) }];
    case VoiceLogKind.UNSPECIFIED:
      return [];
  }
}

export function usePlayerVoiceLogs(playerUuid: string) {
  const path = `/v1/panel/players/${encodeURIComponent(playerUuid)}/voice-logs`;
  return useQuery({
    queryKey: [path],
    queryFn: async () => (await protoFetch(PlayerVoiceLogsResponseSchema, path)).entries.flatMap(entryOf),
    refetchOnWindowFocus: false,
  });
}
