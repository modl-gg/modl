import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Pause, Play } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { cn } from '@/lib/utils';
import type { VoiceArchive } from './voice-archive';
import { formatClipTime, voiceLanes, type VoiceLane } from './voice-lanes';
import { VoicePlayback, canPlayOggOpus } from './voice-playback';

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

function drawLanes(canvas: HTMLCanvasElement, lanes: readonly VoiceLane[], durationMs: number, muted: ReadonlySet<number>): void {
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
    const alpha = muted.has(lane.index) ? 0.25 : 1;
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

interface VoiceClipPlayerProps {
  readonly archive: VoiceArchive;
  readonly durationMs: number;
}

export function VoiceClipPlayer({ archive, durationMs }: VoiceClipPlayerProps) {
  const { t } = useTranslation();
  const lanes = useMemo(() => voiceLanes(archive), [archive]);
  const playbackRef = useRef<VoicePlayback | null>(null);
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState<ReadonlySet<number>>(() => new Set());
  const [supported] = useState(canPlayOggOpus);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const playheadRef = useRef<HTMLDivElement>(null);
  const clockRef = useRef<HTMLSpanElement>(null);
  const sliderRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const created = new VoicePlayback(archive.tracks, durationMs);
    playbackRef.current = created;
    return () => {
      created.dispose();
      if (playbackRef.current === created) playbackRef.current = null;
    };
  }, [archive, durationMs]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (canvas === null) return undefined;
    const redraw = () => { drawLanes(canvas, lanes, durationMs, muted); };
    redraw();
    const observer = new ResizeObserver(redraw);
    observer.observe(canvas);
    return () => { observer.disconnect(); };
  }, [durationMs, lanes, muted]);

  useEffect(() => {
    let frame = 0;
    const tick = () => {
      const playback = playbackRef.current;
      frame = requestAnimationFrame(tick);
      if (playback === null) return;
      const now = playback.timeMs();
      const fraction = durationMs > 0 ? now / durationMs : 0;
      if (playheadRef.current !== null) playheadRef.current.style.left = `${String(fraction * 100)}%`;
      if (clockRef.current !== null) clockRef.current.textContent = `${formatClipTime(now)} / ${formatClipTime(durationMs)}`;
      sliderRef.current?.setAttribute('aria-valuenow', String(Math.round(now)));
      sliderRef.current?.setAttribute('aria-valuetext', formatClipTime(now));
      playback.keepInSync();
      if (playing && !playback.isPlaying) setPlaying(false);
    };
    frame = requestAnimationFrame(tick);
    return () => { cancelAnimationFrame(frame); };
  }, [durationMs, playing]);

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
    playbackRef.current?.seek(((event.clientX - bounds.left) / Math.max(1, bounds.width)) * durationMs);
  };

  const handleKey = (event: KeyboardEvent<HTMLDivElement>) => {
    const playback = playbackRef.current;
    if (playback === null) return;
    if (event.key === 'ArrowRight') playback.seek(playback.timeMs() + SEEK_STEP_MS);
    else if (event.key === 'ArrowLeft') playback.seek(playback.timeMs() - SEEK_STEP_MS);
    else if (event.key === 'Home') playback.seek(0);
    else if (event.key === 'End') playback.seek(durationMs);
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

  return (
    <div className="space-y-2" data-voice-player>
      <div className="flex items-center gap-3">
        <Button type="button" size="icon" variant="outline" disabled={!supported} onClick={toggle}
          aria-label={playing ? t('voiceClip.player.pause') : t('voiceClip.player.play')}>
          {playing ? <Pause aria-hidden="true" /> : <Play aria-hidden="true" />}
        </Button>
        <span ref={clockRef} className="font-mono text-xs tabular-nums text-muted-foreground">
          {`${formatClipTime(0)} / ${formatClipTime(durationMs)}`}
        </span>
      </div>
      <div className="flex">
        <ul className="w-32 shrink-0" style={{ paddingTop: RULER_HEIGHT }}>
          {lanes.map((lane) => (
            <li key={lane.index} style={{ height: LANE_HEIGHT }} className="flex items-center">
              <button
                type="button"
                aria-pressed={!muted.has(lane.index)}
                onClick={() => { toggleMute(lane.index); }}
                className={cn('truncate text-left text-xs', lane.role === 'target' ? 'font-medium text-foreground' : 'text-muted-foreground',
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
