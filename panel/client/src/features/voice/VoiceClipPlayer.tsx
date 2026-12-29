import { useCallback, useEffect, useEffectEvent, useImperativeHandle, useMemo, useRef, useState, type KeyboardEvent, type PointerEvent, type Ref } from 'react';
import { useTranslation } from 'react-i18next';
import { Headphones, Pause, Play } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { SegmentedControl } from '@/components/ui/SegmentedControl';
import { cn } from '@/lib/utils';
import type { VoiceArchive } from '@/features/voice/audio/voice-archive';
import { formatClipTime, voiceLanes, type VoiceLane } from './audio/voice-lanes';
import { VoicePlayback, canPlayOggOpus } from './audio/voice-playback';

const LANE_HEIGHT = 36;
const RULER_HEIGHT = 18;
const SEEK_STEP_MS = 5_000;
const ROLE_TONES: Readonly<Record<VoiceLane['role'], string>> = {
  target: '--primary',
  reporter: '--muted-foreground',
  context: '--muted-foreground',
};

function cssColor(element: Element, variable: string, alpha = 1): string {
  const value = getComputedStyle(element).getPropertyValue(variable).trim();
  return value === '' ? `rgba(128, 128, 128, ${String(alpha)})` : `hsl(${value} / ${String(alpha)})`;
}

function tickStep(durationMs: number): number {
  if (durationMs <= 30_000) return 1_000;
  if (durationMs <= 120_000) return 5_000;
  return 10_000;
}

function drawLanes(canvas: HTMLCanvasElement, lanes: readonly VoiceLane[], durationMs: number, audible: ReadonlySet<number>): void {
  const context = canvas.getContext('2d');
  if (context === null) return;
  const ratio = window.devicePixelRatio || 1;
  const width = canvas.clientWidth;
  const height = RULER_HEIGHT + lanes.length * LANE_HEIGHT;
  canvas.width = Math.round(width * ratio);
  canvas.height = Math.round(height * ratio);
  context.setTransform(ratio, 0, 0, ratio, 0, 0);
  context.clearRect(0, 0, width, height);
  const x = (ms: number) => (ms / Math.max(1, durationMs)) * width;
  const step = tickStep(durationMs);
  context.fillStyle = cssColor(canvas, '--muted-foreground', 0.6);
  context.font = '10px ui-monospace, monospace';
  for (let tick = 0; tick <= durationMs; tick += step) {
    const left = Math.round(x(tick)) + 0.5;
    context.fillRect(left, RULER_HEIGHT - (tick % (step * 5) === 0 ? 8 : 4), 1, tick % (step * 5) === 0 ? 8 : 4);
    if (tick % (step * 5) === 0 && left + 24 < width) context.fillText(formatClipTime(tick), left + 3, 10);
  }
  context.fillStyle = cssColor(canvas, '--border');
  lanes.forEach((_, row) => { context.fillRect(0, RULER_HEIGHT + row * LANE_HEIGHT, width, 1); });
  lanes.forEach((lane, row) => {
    const top = RULER_HEIGHT + row * LANE_HEIGHT;
    const tone = ROLE_TONES[lane.role];
    const alpha = audible.has(lane.index) ? 1 : 0.25;
    context.fillStyle = cssColor(canvas, tone, 0.14 * alpha);
    for (const span of lane.spans) context.fillRect(x(span.startMs), top + 4, Math.max(1, x(span.endMs) - x(span.startMs)), LANE_HEIGHT - 8);
    context.fillStyle = cssColor(canvas, tone, 0.85 * alpha);
    const middle = top + LANE_HEIGHT / 2;
    for (const peak of lane.peaks) {
      const half = Math.max(1, peak.level * (LANE_HEIGHT / 2 - 6));
      context.fillRect(x(peak.startMs), middle - half, Math.max(1, x(peak.durationMs) - x(0)), half * 2);
    }
  });
}

const RATES = ['0.5', '0.75', '1', '1.25', '1.5', '2'] as const;
type Rate = (typeof RATES)[number];

export interface VoiceClipControls {
  readonly seek: (timeMs: number) => void;
}

interface VoiceClipPlayerProps {
  readonly archive: VoiceArchive;
  readonly durationMs: number;
  readonly speakerNames: ReadonlyMap<number, string>;
  readonly startMs?: number | undefined;
  readonly controls?: Ref<VoiceClipControls> | undefined;
}

export function VoiceClipPlayer({ archive, durationMs, speakerNames, startMs, controls }: VoiceClipPlayerProps) {
  const { t } = useTranslation();
  const lanes = useMemo(() => voiceLanes(archive, speakerNames), [archive, speakerNames]);
  const playbackRef = useRef<VoicePlayback | null>(null);
  const [playing, setPlaying] = useState(false);
  const [rate, setRate] = useState<Rate>('1');
  const [muted, setMuted] = useState<ReadonlySet<number>>(() => new Set());
  const [solo, setSolo] = useState<number | null>(null);
  const [supported] = useState(canPlayOggOpus);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const playheadRef = useRef<HTMLDivElement>(null);
  const clockRef = useRef<HTMLSpanElement>(null);
  const sliderRef = useRef<HTMLDivElement>(null);

  const showPosition = useCallback((now: number) => {
    const fraction = durationMs > 0 ? now / durationMs : 0;
    if (playheadRef.current !== null) playheadRef.current.style.left = `${String(fraction * 100)}%`;
    if (clockRef.current !== null) clockRef.current.textContent = `${formatClipTime(now)} / ${formatClipTime(durationMs)}`;
    sliderRef.current?.setAttribute('aria-valuenow', String(Math.round(now)));
    sliderRef.current?.setAttribute('aria-valuetext', formatClipTime(now));
  }, [durationMs]);

  const currentSettings = useEffectEvent(() => ({ rate: Number(rate), muted, solo }));
  const currentStartMs = useEffectEvent(() => startMs ?? 0);

  useEffect(() => {
    const created = new VoicePlayback(archive.tracks, durationMs, currentSettings());
    playbackRef.current = created;
    created.seek(currentStartMs());
    showPosition(created.timeMs());
    return () => {
      created.dispose();
      if (playbackRef.current === created) playbackRef.current = null;
    };
  }, [archive, durationMs, showPosition]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (canvas === null) return undefined;
    const audible = new Set(lanes.filter((lane) => (solo === null ? !muted.has(lane.index) : solo === lane.index)).map((lane) => lane.index));
    const redraw = () => { drawLanes(canvas, lanes, durationMs, audible); };
    redraw();
    const observer = new ResizeObserver(redraw);
    observer.observe(canvas);
    return () => { observer.disconnect(); };
  }, [durationMs, lanes, muted, solo]);

  useEffect(() => {
    if (!playing) return undefined;
    let frame = 0;
    const tick = () => {
      const playback = playbackRef.current;
      if (playback === null) return;
      showPosition(playback.timeMs());
      playback.keepInSync();
      if (!playback.isPlaying) {
        setPlaying(false);
        return;
      }
      frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => { cancelAnimationFrame(frame); };
  }, [playing, showPosition]);

  const seek = useCallback((timeMs: number) => {
    const playback = playbackRef.current;
    if (playback === null) return;
    playback.seek(timeMs);
    showPosition(playback.timeMs());
  }, [showPosition]);

  useEffect(() => {
    if (startMs !== undefined) seek(startMs);
  }, [seek, startMs]);

  useImperativeHandle(controls, () => ({ seek }), [seek]);

  const toggle = () => {
    const playback = playbackRef.current;
    if (playback === null) return;
    if (playback.isPlaying) {
      playback.pause();
      setPlaying(false);
      return;
    }
    setPlaying(true);
    playback.play().catch(() => {
      playback.pause();
      setPlaying(false);
    });
  };

  const seekAt = (event: PointerEvent<HTMLDivElement>) => {
    const bounds = event.currentTarget.getBoundingClientRect();
    seek(((event.clientX - bounds.left) / Math.max(1, bounds.width)) * durationMs);
  };

  const handleKey = (event: KeyboardEvent<HTMLDivElement>) => {
    const playback = playbackRef.current;
    if (playback === null) return;
    if (event.key === 'ArrowRight') seek(playback.timeMs() + SEEK_STEP_MS);
    else if (event.key === 'ArrowLeft') seek(playback.timeMs() - SEEK_STEP_MS);
    else if (event.key === 'Home') seek(0);
    else if (event.key === 'End') seek(durationMs);
    else if (event.key === ' ') toggle();
    else return;
    event.preventDefault();
  };

  const toggleMute = (index: number) => {
    const next = new Set(muted);
    if (next.has(index)) next.delete(index);
    else next.add(index);
    playbackRef.current?.setMuted(index, next.has(index));
    setMuted(next);
  };

  const toggleSolo = (index: number) => {
    const next = solo === index ? null : index;
    playbackRef.current?.setSolo(next);
    setSolo(next);
  };

  const changeRate = (next: Rate) => {
    playbackRef.current?.setRate(Number(next));
    setRate(next);
  };

  return (
    <div className="space-y-2" data-voice-player>
      <div className="flex items-center gap-3">
        <Button type="button" size="icon" variant="secondary" disabled={!supported} onClick={toggle}
          aria-label={playing ? t('voiceClip.player.pause') : t('voiceClip.player.play')}>
          {playing ? <Pause aria-hidden="true" /> : <Play aria-hidden="true" />}
        </Button>
        <span ref={clockRef} className="font-mono text-xs tabular-nums text-muted-foreground">
          {`${formatClipTime(0)} / ${formatClipTime(durationMs)}`}
        </span>
        <SegmentedControl
          label={t('voiceClip.player.rate')}
          value={rate}
          options={RATES.map((value) => ({ value, label: t('voiceClip.player.rateValue', { rate: value }) }))}
          onValueChange={changeRate}
          className="ml-auto w-auto max-w-72"
        />
      </div>
      <div className="flex">
        <ul className="w-36 shrink-0" style={{ paddingTop: RULER_HEIGHT }}>
          {lanes.map((lane) => (
            <li key={lane.index} style={{ height: LANE_HEIGHT }} className="flex items-center gap-1">
              <button
                type="button"
                aria-pressed={solo === lane.index}
                aria-label={t('voiceClip.player.solo', { name: lane.speakerName })}
                onClick={() => { toggleSolo(lane.index); }}
                className={cn('shrink-0 rounded p-1 text-muted-foreground hover:text-foreground', solo === lane.index && 'text-primary')}
              >
                <Headphones className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
              <button
                type="button"
                aria-pressed={!muted.has(lane.index)}
                onClick={() => { toggleMute(lane.index); }}
                className={cn('min-w-0 truncate text-left text-xs', lane.role === 'target' ? 'font-medium text-foreground' : 'text-muted-foreground',
                  muted.has(lane.index) && 'line-through opacity-60')}
              >
                {lane.speakerName}
              </button>
            </li>
          ))}
        </ul>
        <div
          ref={sliderRef}
          role="slider"
          tabIndex={0}
          aria-label={t('voiceClip.player.position')}
          aria-valuemin={0}
          aria-valuemax={durationMs}
          aria-valuenow={0}
          className="relative min-w-0 flex-1 cursor-pointer touch-none outline-none focus-visible:ring-2 focus-visible:ring-ring"
          onPointerDown={(event) => {
            event.currentTarget.setPointerCapture(event.pointerId);
            seekAt(event);
          }}
          onPointerMove={(event) => { if (event.buttons === 1) seekAt(event); }}
          onKeyDown={handleKey}
        >
          <canvas ref={canvasRef} className="block w-full" style={{ height: RULER_HEIGHT + lanes.length * LANE_HEIGHT }} />
          <div ref={playheadRef} className="pointer-events-none absolute inset-y-0 w-px bg-foreground" style={{ left: '0%' }} />
        </div>
      </div>
    </div>
  );
}
