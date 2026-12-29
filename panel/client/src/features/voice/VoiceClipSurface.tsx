import { useMemo, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Notice } from '@/components/ui/Notice';
import { useVoiceClip, useVoiceClipArchive, useVoiceTranscript } from '@/features/voice/voice-clips';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { readVoiceArchive, type VoiceArchive } from '@/features/voice/audio/voice-archive';
import { VoiceAccessList } from './VoiceAccessList';
import { VoiceClipLabels } from './VoiceClipLabels';
import { VoiceClipPlayer, type VoiceClipControls } from './VoiceClipPlayer';
import { VoiceLoadFailure } from './VoiceLoadFailure';
import { VoiceProvenance } from './VoiceProvenance';
import { VoiceTranscriptList } from './VoiceTranscriptList';

type ParsedArchive = { readonly archive: VoiceArchive } | { readonly failed: true };

export function parseArchive(bytes: Uint8Array<ArrayBuffer> | undefined): ParsedArchive | null {
  if (bytes === undefined) return null;
  try {
    return { archive: readVoiceArchive(bytes) };
  } catch {
    return { failed: true };
  }
}

export function ArchiveSpinner() {
  return <div className="flex justify-center py-10"><LoadingSpinner className="h-6 w-6 text-muted-foreground" /></div>;
}

export function VoiceClipSurface({ clipId, startMs }: { readonly clipId: string; readonly startMs: number | null }) {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const clip = useVoiceClip(clipId);
  const complete = clip.data?.status === 'complete';
  const file = useVoiceClipArchive(clip.data);
  const transcript = useVoiceTranscript(clip.data);
  const parsed = useMemo(() => parseArchive(file.data), [file.data]);
  const controlsRef = useRef<VoiceClipControls>(null);
  const tracks = clip.data?.tracks;
  const speakerNames = useMemo(() => new Map((tracks ?? []).map((track) => [track.index, track.speakerName])), [tracks]);
  const targetTracks = useMemo(() => new Set((tracks ?? []).filter((track) => track.role === 'target').map((track) => track.index)), [tracks]);

  if (clip.isPending) return <ArchiveSpinner />;
  if (clip.isLoadingError) {
    return <VoiceLoadFailure message={t('voiceClip.failure.load')} onRetry={() => { void clip.refetch(); }} />;
  }
  if (clip.data === null) return <Notice variant="error">{t('voiceClip.failure.missing')}</Notice>;
  const details = clip.data;

  return (
    <div className="space-y-5">
      {details.status === 'pending' && <Notice variant="info">{t('voiceClip.failure.processing')}</Notice>}
      {details.status === 'failed' && <Notice variant="error">{t('voiceClip.failure.failed')}</Notice>}
      {complete && file.isPending && <ArchiveSpinner />}
      {complete && file.isLoadingError && (
        <VoiceLoadFailure message={t('voiceClip.failure.load')} onRetry={() => { void file.refetch(); }} />
      )}
      {parsed !== null && ('failed' in parsed
        ? <Notice variant="error">{t('voiceClip.failure.unreadable')}</Notice>
        : (
          <VoiceClipPlayer
            archive={parsed.archive}
            durationMs={parsed.archive.manifest.durationMs}
            speakerNames={speakerNames}
            startMs={startMs ?? undefined}
            controls={controlsRef}
          />
        ))}
      {transcript.isLoadingError && (
        <VoiceLoadFailure message={t('voiceClip.transcript.loadFailed')} onRetry={() => { void transcript.refetch(); }} />
      )}
      <VoiceTranscriptList
        lines={transcript.data?.lines ?? []}
        speakerNames={speakerNames}
        targetTracks={targetTracks}
        onSeek={(timeMs) => { controlsRef.current?.seek(timeMs); }}
      />
      {complete && hasPermission(PERMISSIONS.PUNISHMENT_MODIFY) && <VoiceClipLabels key={details.id} clip={details} />}
      <VoiceProvenance clip={details} />
      <VoiceAccessList entries={details.access} />
    </div>
  );
}
