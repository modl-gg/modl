import { Suspense, lazy, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Captions, Download, Lock, LockOpen, Share2, Trash2 } from 'lucide-react';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { MediaCopyLinkAction } from '@/features/media/MediaCopyLinkAction';
import { useMediaDialogParam } from '@/features/media/use-media-dialog';
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/Dialog';
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/DropdownMenu';
import { IconAction } from '@/components/ui/IconAction';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import {
  useDeleteVoiceClip,
  usePreserveVoiceClip,
  useReleaseVoiceClip,
  useTranscribeVoiceClip,
  useVoiceClip,
  useVoiceClipDownload,
  useVoiceTranscript,
  type TranscriptStatusId,
  type VoiceTranscriptTrackInfo,
  type VoiceClip,
  type VoiceTrackInfo,
} from '@/features/voice/voice-clips';
import { apiErrorCode } from '@/api/http-error';
import { saveBlob } from '@/lib/browser/save-blob';
import { storedZip } from '@/features/voice/audio/stored-zip';
import { readVoiceArchive } from '@/features/voice/audio/voice-archive';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { VoiceReasonDialog } from './VoiceReasonDialog';
import { VOICE_SEARCH_PARAM } from './use-voice-dialog';
import { canMixVoice, mixVoiceTracks } from './audio/voice-mix';

const VoiceClipSurface = lazy(async () => import('./VoiceClipSurface').then((module) => ({ default: module.VoiceClipSurface })));
const MediaShareDialog = lazy(async () => import('@/features/media/MediaShareDialog').then((module) => ({ default: module.MediaShareDialog })));

type ReasonAction = 'preserve' | 'release' | 'delete';

function clipFileName(clip: VoiceClip, extension: string): string {
  return `voice-${clip.targetName || clip.targetUuid}-${clip.id}.${extension}`;
}

function provenanceRecord(clip: VoiceClip) {
  return {
    clipId: clip.id,
    targetUuid: clip.targetUuid,
    targetName: clip.targetName,
    serverName: clip.serverName,
    createdAt: clip.createdAt === null ? null : new Date(clip.createdAt).toISOString(),
    durationMs: clip.durationMs,
    tracks: clip.tracks,
    provenance: clip.provenance,
    preserved: clip.preserved,
    minimizedAt: clip.minimizedAt === null ? null : new Date(clip.minimizedAt).toISOString(),
    access: clip.access.map((entry) => ({
      staffName: entry.staffName,
      access: entry.access,
      accessedAt: entry.accessedAt === null ? null : new Date(entry.accessedAt).toISOString(),
    })),
  };
}

function DownloadActions({ clip }: { readonly clip: VoiceClip }) {
  const { t } = useTranslation();
  const download = useVoiceClipDownload(clip);
  const [busy, setBusy] = useState(false);

  const run = async (task: () => Promise<void>) => {
    setBusy(true);
    try {
      await task();
    } catch {
      toast({ title: t('toast.error'), description: t('voiceClip.failure.download'), variant: 'destructive' });
    } finally {
      setBusy(false);
    }
  };

  const downloadClip = async () => run(async () => {
    const bytes = await download();
    saveBlob(new Blob([bytes], { type: 'application/zip' }), clipFileName(clip, 'modlvoice'));
  });

  const downloadMix = async () => run(async () => {
    const archive = readVoiceArchive(await download());
    saveBlob(await mixVoiceTracks(archive.tracks, archive.manifest.durationMs), clipFileName(clip, 'wav'));
  });

  const downloadTrack = async (track: VoiceTrackInfo) => run(async () => {
    const archive = readVoiceArchive(await download());
    const position = archive.manifest.tracks.findIndex((entry) => entry.index === track.index);
    const bytes = archive.tracks[position];
    if (bytes === undefined) throw new Error('track missing');
    saveBlob(new Blob([bytes], { type: 'audio/ogg' }), clipFileName(clip, `${track.speakerName || String(track.index)}.opus`));
  });

  const downloadWithProvenance = async () => run(async () => {
    const bytes = await download();
    const provenance = new TextEncoder().encode(`${JSON.stringify(provenanceRecord(clip), null, 2)}\n`);
    saveBlob(storedZip([
      { name: clipFileName(clip, 'modlvoice'), data: bytes },
      { name: 'provenance.json', data: provenance },
    ]), clipFileName(clip, 'zip'));
  });

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <IconAction icon={Download} label={t('voiceClip.download.title')} disabled={busy} />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        <DropdownMenuItem onSelect={() => { void downloadClip(); }}>{t('voiceClip.download.clip')}</DropdownMenuItem>
        <DropdownMenuItem onSelect={() => { void downloadWithProvenance(); }}>{t('voiceClip.download.provenance')}</DropdownMenuItem>
        {canMixVoice() && <DropdownMenuItem onSelect={() => { void downloadMix(); }}>{t('voiceClip.download.mix')}</DropdownMenuItem>}
        {clip.tracks.length > 1 && clip.tracks.map((track) => (
          <DropdownMenuItem key={track.index} onSelect={() => { void downloadTrack(track); }}>
            {t('voiceClip.download.track', { name: track.speakerName })}
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

const TRANSCRIBE_FAILURE_KEYS: Readonly<Record<string, string>> = {
  TRANSCRIPTION_STAFF_LIMIT: 'voiceClip.transcribe.failure.limit',
  TRANSCRIPTION_NOT_CONFIGURED: 'voiceClip.transcribe.failure.notConfigured',
  TRANSCRIPTION_CLIP_NOT_READY: 'voiceClip.transcribe.failure.notReady',
};

function TranscribeAction({ clip }: { readonly clip: VoiceClip }) {
  const { t } = useTranslation();
  const transcript = useVoiceTranscript(clip);
  const transcribe = useTranscribeVoiceClip(clip.id);
  const states = transcript.data?.tracks ?? [];
  const targets = new Set(clip.tracks.filter((track) => track.role === 'target').map((track) => track.index));
  const transcribable = (status: TranscriptStatusId) => status === 'notRequested' || status === 'failed' || status === 'skipped';
  const targetOpen = targets.size === 0 || states.some((track) => targets.has(track.trackIndex) && transcribable(track.status));
  const openInFull = (track: VoiceTranscriptTrackInfo) => transcribable(track.status) || (track.status === 'done' && !track.fullTrack);
  const allTracksOpen = states.some(openInFull);
  const available = transcript.data?.transcriptionAvailable ?? false;

  const run = (allTracks: boolean) => {
    transcribe.mutate(allTracks, {
      onError: (error) => {
        const code = apiErrorCode(error);
        const key = code === null ? undefined : TRANSCRIBE_FAILURE_KEYS[code];
        toast({ title: t('toast.error'), description: t(key ?? 'voiceClip.failure.action'), variant: 'destructive' });
      },
    });
  };

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <IconAction icon={Captions} label={t('voiceClip.transcribe.title')} disabled={!available || !allTracksOpen || transcribe.isPending} />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        <DropdownMenuItem disabled={!targetOpen} onSelect={() => { run(false); }}>{t('voiceClip.transcribe.target')}</DropdownMenuItem>
        {clip.tracks.length > 1 && (
          <DropdownMenuItem disabled={!allTracksOpen} onSelect={() => { run(true); }}>{t('voiceClip.transcribe.allTracks')}</DropdownMenuItem>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

function ClipActions({ clip, panelLink, onDeleted }: { readonly clip: VoiceClip; readonly panelLink: string; readonly onDeleted: () => void }) {
  const { t } = useTranslation();
  const { hasPermission, isSuperAdmin } = usePermissions();
  const [sharing, setSharing] = useState(false);
  const [reasonAction, setReasonAction] = useState<ReasonAction | null>(null);
  const preserve = usePreserveVoiceClip(clip.id);
  const release = useReleaseVoiceClip(clip.id);
  const remove = useDeleteVoiceClip(clip.id);
  const complete = clip.status === 'complete';

  const submitReason = (reason: string) => {
    const onError = () => {
      toast({ title: t('toast.error'), description: t('voiceClip.failure.action'), variant: 'destructive' });
    };
    switch (reasonAction) {
      case 'preserve':
        preserve.mutate(reason, { onSuccess: () => { setReasonAction(null); }, onError });
        return;
      case 'release':
        release.mutate(reason, { onSuccess: () => { setReasonAction(null); }, onError });
        return;
      case 'delete':
        remove.mutate(reason, { onSuccess: () => { setReasonAction(null); onDeleted(); }, onError });
        return;
      case null:
        return;
    }
  };

  const reasonTitles: Readonly<Record<ReasonAction, string>> = {
    preserve: t('voiceClip.preserve.title'),
    release: t('voiceClip.release.title'),
    delete: t('voiceClip.delete.title'),
  };

  return (
    <>
      <MediaCopyLinkAction panelLink={panelLink} />
      {complete && <DownloadActions clip={clip} />}
      {complete && hasPermission(PERMISSIONS.TICKET_REPLY_ALL) && <TranscribeAction clip={clip} />}
      {complete && hasPermission(PERMISSIONS.VOICE_SHARE) && (
        <IconAction icon={Share2} label={t('media.share.title.voice')} onClick={() => { setSharing(true); }} />
      )}
      {isSuperAdmin && clip.preserved !== null && (
        <IconAction icon={LockOpen} label={t('voiceClip.release.title')} onClick={() => { setReasonAction('release'); }} />
      )}
      {isSuperAdmin && clip.preserved === null && complete && (
        <IconAction icon={Lock} label={t('voiceClip.preserve.title')} onClick={() => { setReasonAction('preserve'); }} />
      )}
      {hasPermission(PERMISSIONS.PUNISHMENT_MODIFY) && (
        <IconAction
          icon={Trash2}
          label={t('voiceClip.delete.title')}
          destructive
          disabled={clip.preserved !== null}
          onClick={() => { setReasonAction('delete'); }}
        />
      )}
      {sharing && (
        <ErrorBoundary
          resetKey={clip.id}
          onFailed={() => {
            setSharing(false);
            toast({ title: t('pages.routeLoadFailed'), variant: 'destructive' });
          }}
        >
          <Suspense fallback={null}>
            <MediaShareDialog kind="voice" mediaId={clip.id} open onOpenChange={setSharing} onCloseAutoFocus={() => undefined} />
          </Suspense>
        </ErrorBoundary>
      )}
      {reasonAction !== null && (
        <VoiceReasonDialog
          title={reasonTitles[reasonAction]}
          action={reasonTitles[reasonAction]}
          destructive={reasonAction === 'delete'}
          pending={preserve.isPending || release.isPending || remove.isPending}
          onSubmit={submitReason}
          onClose={() => { setReasonAction(null); }}
        />
      )}
    </>
  );
}

function VoiceHeading({ clip }: { readonly clip: VoiceClip | null }) {
  const { t } = useTranslation();
  const details = clip === null ? [] : [clip.createdAt === null ? '' : formatDateWithTime(new Date(clip.createdAt)), clip.serverName]
    .filter((part) => part !== '');
  return (
    <div className="flex min-w-0 items-baseline gap-3">
      <DialogTitle className="truncate text-base">{clip?.targetName || t('voiceClip.title')}</DialogTitle>
      {details.length > 0 && <p className="hidden truncate text-xs text-muted-foreground sm:block">{details.join(' · ')}</p>}
    </div>
  );
}

interface VoiceDialogProps {
  readonly clipId: string;
  readonly startMs: number | null;
  readonly panelLink: string;
  readonly onClose: () => void;
}

function VoiceDialog({ clipId, startMs, panelLink, onClose }: VoiceDialogProps) {
  const clip = useVoiceClip(clipId);
  const loaded = clip.data ?? null;
  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent aria-describedby={undefined} className="flex max-h-[90dvh] max-w-3xl flex-col gap-0 overflow-hidden p-0">
        <header className="flex h-12 shrink-0 items-center justify-between gap-3 border-b pl-4 pr-12">
          <VoiceHeading clip={loaded} />
          <div className="flex shrink-0 items-center gap-1">
            {loaded !== null && <ClipActions clip={loaded} panelLink={panelLink} onDeleted={onClose} />}
          </div>
        </header>
        <div className="min-h-0 flex-1 overflow-y-auto p-4">
          <ErrorBoundary resetKey={clipId}>
            <Suspense fallback={null}>
              <VoiceClipSurface clipId={clipId} startMs={startMs} />
            </Suspense>
          </ErrorBoundary>
        </div>
      </DialogContent>
    </Dialog>
  );
}

export function VoiceDialogHost() {
  const { mediaId, close, panelLink, atMs } = useMediaDialogParam(VOICE_SEARCH_PARAM);
  if (mediaId === '') return null;
  return <VoiceDialog key={mediaId} clipId={mediaId} startMs={atMs} panelLink={panelLink} onClose={close} />;
}
