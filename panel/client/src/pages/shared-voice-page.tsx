import { useMemo, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { useParams } from 'wouter';
import { BrandLogo } from '@/components/brand/BrandLogo';
import { SourceCodeLink } from '@/components/layout/SourceCodeLink';
import { Button } from '@/components/ui/button';
import { Notice } from '@/components/ui/notice';
import { ArchiveSpinner, parseArchive } from '@/components/voice/VoiceClipSurface';
import { VoiceClipPlayer, type VoiceClipControls } from '@/components/voice/VoiceClipPlayer';
import { VoiceTranscriptList } from '@/components/voice/VoiceTranscriptList';
import { useSharedVoiceClip, useSharedVoiceClipArchive, type SharedVoiceClip } from '@/hooks/data/voice-clips';
import { formatDateWithTime } from '@/utils/date-utils';

function targetTracksOf(clip: SharedVoiceClip, archiveTracks: readonly { readonly index: number }[]): ReadonlySet<number> {
  return new Set([...archiveTracks.map((track) => track.index), ...clip.transcript.map((line) => line.trackIndex)]);
}

function SharedPlayer({ clip }: { readonly clip: SharedVoiceClip }) {
  const { t } = useTranslation();
  const file = useSharedVoiceClipArchive(clip.fileUrl);
  const parsed = useMemo(() => parseArchive(file.data), [file.data]);
  const archive = parsed !== null && 'archive' in parsed ? parsed.archive : null;
  const targetTracks = useMemo(() => targetTracksOf(clip, archive?.manifest.tracks ?? []), [clip, archive]);
  const speakerNames = useMemo(
    () => new Map([...targetTracks].map((track) => [track, clip.targetName])),
    [targetTracks, clip.targetName],
  );
  const controlsRef = useRef<VoiceClipControls>(null);
  if (file.isPending) return <ArchiveSpinner />;
  if (file.isError) {
    return (
      <div className="flex items-center justify-between gap-3">
        <Notice variant="error" announce className="flex-1">{t('voiceClip.failure.load')}</Notice>
        <Button type="button" variant="outline" size="sm" onClick={() => { void file.refetch(); }}>{t('common.retry')}</Button>
      </div>
    );
  }
  if (archive === null) return <Notice variant="error">{t('voiceClip.failure.unreadable')}</Notice>;
  return (
    <div className="space-y-5">
      <VoiceClipPlayer archive={archive} durationMs={archive.manifest.durationMs} speakerNames={speakerNames} controls={controlsRef} />
      <VoiceTranscriptList lines={clip.transcript} speakerNames={speakerNames} targetTracks={targetTracks} onSeek={(timeMs) => { controlsRef.current?.seek(timeMs); }} />
    </div>
  );
}

export default function SharedVoicePage() {
  const { t } = useTranslation();
  const { token = '' } = useParams<{ token?: string }>();
  const shared = useSharedVoiceClip(token);
  const clip = shared.data ?? null;
  const details = clip === null
    ? []
    : [clip.createdAt === null ? '' : formatDateWithTime(new Date(clip.createdAt)), clip.serverName].filter((part) => part !== '');

  return (
    <div className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-6 px-4 py-8">
      <header className="flex items-center gap-3">
        <BrandLogo icon="homepage" wordmarkClassName="text-xl" imageClassName="h-7 w-auto max-w-24 object-contain" />
        {clip !== null && (
          <div className="flex min-w-0 items-baseline gap-3">
            <h1 className="truncate text-sm font-semibold">{clip.targetName}</h1>
            {details.length > 0 && <p className="hidden truncate text-xs text-muted-foreground sm:block">{details.join(' · ')}</p>}
          </div>
        )}
      </header>
      {shared.isPending && <ArchiveSpinner />}
      {shared.isError && (
        <div className="flex items-center justify-between gap-3">
          <Notice variant="error" announce className="flex-1">{t('voiceClip.failure.load')}</Notice>
          <Button type="button" variant="outline" size="sm" onClick={() => { void shared.refetch(); }}>{t('common.retry')}</Button>
        </div>
      )}
      {shared.data === null && <Notice variant="error">{t('media.share.unavailable')}</Notice>}
      {clip !== null && <SharedPlayer clip={clip} />}
      <SourceCodeLink className="mt-auto" />
    </div>
  );
}
