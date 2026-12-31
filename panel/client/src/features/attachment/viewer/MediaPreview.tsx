import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { FastForward, Pause, Play, Rewind, Volume2, VolumeX } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { Slider } from '@/components/ui/Slider';
import { formatClipTime } from '@/features/voice/audio/voice-lanes';
import { seekStepFor, SHORT_SEEK_MS, shortcutFor } from '@/replay-viewer/ui/stage/shortcuts';
import type { PreviewableFile } from '../attachment-target';
import { PreviewFailure } from './PreviewFailure';
import { StageSpinner } from './StageSpinner';
import { StageLabel, ViewerStage, type StageContext } from './ViewerStage';
import { playableDurationMs } from './media-clock';
import { useStageShortcuts } from './use-stage-shortcuts';

const FULL_VOLUME = 10;
const SIDEWAYS_KEYS: ReadonlyMap<string, string> = new Map([['ArrowUp', 'ArrowRight'], ['ArrowDown', 'ArrowLeft']]);

export interface SoundLevel {
  readonly volume: number;
  readonly muted: boolean;
}

interface MediaPreviewProps extends StageContext {
  readonly file: PreviewableFile;
  readonly sound: SoundLevel;
  readonly onSoundChange: (sound: SoundLevel) => void;
}

interface Clock {
  readonly timeMs: number;
  readonly durationMs: number;
}

interface SeekTrackProps extends Clock {
  readonly onSeek: (timeMs: number) => void;
  readonly onSeekBy: (deltaMs: number) => void;
}

function SeekTrack({ timeMs, durationMs, onSeek, onSeekBy }: SeekTrackProps) {
  const { t } = useTranslation();
  const text = `${formatClipTime(timeMs)} / ${formatClipTime(durationMs)}`;
  return (
    <>
      <Slider
        label={t('voiceClip.player.position')}
        valueText={text}
        min={0}
        max={Math.max(1, durationMs)}
        value={[Math.min(timeMs, durationMs)]}
        onValueChange={([next]) => { if (next !== undefined) onSeek(next); }}
        onKeyDown={(event) => {
          const step = seekStepFor(SIDEWAYS_KEYS.get(event.key) ?? event.key, event.shiftKey);
          if (step === null) return;
          event.preventDefault();
          onSeekBy(step);
        }}
      />
      <StageLabel>{text}</StageLabel>
    </>
  );
}

export function MediaPreview({ file, sound, onSoundChange, failure, ...stage }: MediaPreviewProps) {
  const { t } = useTranslation();
  const mediaRef = useRef<HTMLVideoElement>(null);
  const [clock, setClock] = useState<Clock | null>(null);
  const [playing, setPlaying] = useState(false);
  const [waiting, setWaiting] = useState(true);
  const [failed, setFailed] = useState(false);
  const silent = sound.muted || sound.volume === 0;

  useEffect(() => {
    const media = mediaRef.current;
    if (media === null) return;
    media.volume = sound.volume / FULL_VOLUME;
    media.muted = sound.muted;
  }, [sound]);

  const readClock = () => {
    const media = mediaRef.current;
    if (media !== null) setClock({ timeMs: media.currentTime * 1000, durationMs: playableDurationMs(media) });
  };
  const seek = (timeMs: number) => {
    const media = mediaRef.current;
    if (media === null) return;
    media.currentTime = Math.min(playableDurationMs(media), Math.max(0, timeMs)) / 1000;
    readClock();
  };
  const seekBy = (deltaMs: number) => { seek((mediaRef.current?.currentTime ?? 0) * 1000 + deltaMs); };
  const togglePlay = () => {
    const media = mediaRef.current;
    if (media === null) return;
    if (media.paused) void media.play().catch(() => undefined);
    else media.pause();
  };
  const toggleMuted = () => {
    onSoundChange(silent ? { volume: sound.volume || FULL_VOLUME, muted: false } : { ...sound, muted: true });
  };

  useStageShortcuts(stage.scope, (key, event) => {
    if (key === 'm') {
      if (!event.repeat) toggleMuted();
      return true;
    }
    const action = shortcutFor(event);
    switch (action?.kind) {
      case 'toggle-play':
        if (!event.repeat) togglePlay();
        return true;
      case 'seek-by':
        seekBy(action.deltaMs);
        return true;
      case 'seek-to':
        seek(action.edge === 'start' ? 0 : Number.POSITIVE_INFINITY);
        return true;
      case 'speed':
      case 'fullscreen':
      case 'inventory':
      case 'camera':
      case undefined:
        return false;
    }
  });

  return (
    <ViewerStage
      {...stage}
      controls={!failed && (
        <>
          <IconAction icon={Rewind} label={t('replayViewer.back', { seconds: SHORT_SEEK_MS / 1000 })} onClick={() => { seekBy(-SHORT_SEEK_MS); }} />
          <IconAction icon={playing ? Pause : Play} label={playing ? t('replayViewer.pause') : t('replayViewer.play')} onClick={togglePlay} />
          <IconAction icon={FastForward} label={t('replayViewer.forward', { seconds: SHORT_SEEK_MS / 1000 })} onClick={() => { seekBy(SHORT_SEEK_MS); }} />
        </>
      )}
      trailingControls={!failed && (
        <>
          <IconAction icon={silent ? VolumeX : Volume2} label={silent ? t('attachment.unmute') : t('attachment.mute')} onClick={toggleMuted} />
          <Slider
            className="w-20 px-1 max-sm:hidden"
            label={t('attachment.volume')}
            valueText={`${(silent ? 0 : sound.volume) * FULL_VOLUME}%`}
            max={FULL_VOLUME}
            value={[silent ? 0 : sound.volume]}
            onValueChange={([volume]) => { if (volume !== undefined) onSoundChange({ volume, muted: false }); }}
          />
        </>
      )}
      track={failed || clock === null ? undefined : <SeekTrack {...clock} onSeek={seek} onSeekBy={seekBy} />}
    >
      {failed ? <PreviewFailure {...failure} problem="unreadable" /> : (
        <>
          <video
            ref={mediaRef}
            src={file.url}
            aria-label={file.name}
            playsInline
            preload="auto"
            className="absolute inset-0 h-full w-full object-contain"
            onClick={togglePlay}
            onLoadedMetadata={readClock}
            onDurationChange={readClock}
            onTimeUpdate={readClock}
            onLoadedData={() => { setWaiting(false); }}
            onSuspend={() => { setWaiting(false); }}
            onWaiting={() => { setWaiting(true); }}
            onPlaying={() => { setWaiting(false); }}
            onSeeked={() => { setWaiting(false); }}
            onPlay={() => { setPlaying(true); }}
            onPause={() => { setPlaying(false); }}
            onEnded={() => { setPlaying(false); }}
            onError={() => { setFailed(true); }}
          />
          {waiting && <StageSpinner />}
        </>
      )}
    </ViewerStage>
  );
}
