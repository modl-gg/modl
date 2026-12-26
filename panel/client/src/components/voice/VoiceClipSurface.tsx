import { useMemo, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { LoadingSpinner } from '@/components/ui/loading-spinner';
import { Notice } from '@/components/ui/notice';
import { useVoiceClip, useVoiceClipArchive, useVoiceTranscript } from '@/hooks/data/voice-clips';
import { PERMISSIONS, usePermissions } from '@/hooks/use-permissions';
import { readVoiceArchive, type VoiceArchive } from '@/lib/voice-archive';
import { VoiceAccessList } from './VoiceAccessList';
import { VoiceClipLabels } from './VoiceClipLabels';
import { VoiceClipPlayer, type VoiceClipControls } from './VoiceClipPlayer';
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
  const file = useVoiceClipArchive(clipId, complete);
  const transcript = useVoiceTranscript(clipId, complete);
  const parsed = useMemo(() => parseArchive(file.data), [file.data]);
  const controlsRef = useRef<VoiceClipControls>(null);
  const tracks = clip.data?.tracks;
  const speakerNames = useMemo(() => new Map((tracks ?? []).map((track) => [track.index, track.speakerName])), [tracks]);
  const targetTracks = useMemo(() => new Set((tracks ?? []).filter((track) => track.role === 'target').map((track) => track.index)), [tracks]);

  if (clip.isPending) return <ArchiveSpinner />;
  if (clip.isLoadingError) {
    return (
      <div className="flex items-center justify-between gap-3">
        <Notice variant="error" announce className="flex-1">{t('voiceClip.failure.load')}</Notice>
        <Button type="button" variant="outline" size="sm" onClick={() => { void clip.refetch(); }}>{t('common.retry')}</Button>
      </div>
    );
  }
  if (clip.data === null) return <Notice variant="error">{t('voiceClip.failure.missing')}</Notice>;
  const details = clip.data;

  return (
    <div className="space-y-5">
      {details.status === 'pending' && <Notice variant="info">{t('voiceClip.failure.processing')}</Notice>}
      {details.status === 'failed' && <Notice variant="error">{t('voiceClip.failure.failed')}</Notice>}
      {complete && file.isPending && <ArchiveSpinner />}
      {complete && file.isLoadingError && (
        <div className="flex items-center justify-between gap-3">
          <Notice variant="error" announce className="flex-1">{t('voiceClip.failure.load')}</Notice>
          <Button type="button" variant="outline" size="sm" onClick={() => { void file.refetch(); }}>{t('common.retry')}</Button>
        </div>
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
