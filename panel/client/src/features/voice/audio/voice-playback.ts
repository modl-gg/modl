import { PlaybackClock } from './playback-clock';

const OPUS_TYPE = 'audio/ogg; codecs=opus';
const DRIFT_TOLERANCE_S = 0.08;

export interface PlaybackSettings {
  readonly rate: number;
  readonly muted: ReadonlySet<number>;
  readonly solo: number | null;
}

export function canPlayOggOpus(): boolean {
  if (typeof document === 'undefined') return false;
  return document.createElement('audio').canPlayType(OPUS_TYPE) !== '';
}

export class VoicePlayback {
  private readonly elements: HTMLAudioElement[];
  private readonly urls: string[];
  private readonly durationMs: number;
  private readonly clock: PlaybackClock;
  private readonly muted: Set<number>;
  private solo: number | null;

  constructor(tracks: readonly Uint8Array<ArrayBuffer>[], durationMs: number, initial: PlaybackSettings) {
    this.durationMs = durationMs;
    this.clock = new PlaybackClock(durationMs);
    this.muted = new Set(initial.muted);
    this.solo = initial.solo;
    this.urls = tracks.map((track) => URL.createObjectURL(new Blob([track], { type: OPUS_TYPE })));
    this.elements = this.urls.map((url) => {
      const element = new Audio(url);
      element.preload = 'auto';
      element.preservesPitch = true;
      return element;
    });
    this.setRate(initial.rate);
    this.applyAudibility();
  }

  get isPlaying(): boolean {
    return this.clock.running;
  }

  timeMs(): number {
    const time = this.clock.timeAt(performance.now());
    if (this.clock.running && time >= this.durationMs) this.pause();
    return time;
  }

  async play(): Promise<void> {
    const now = performance.now();
    this.clock.start(now);
    this.align(this.clock.timeAt(now));
    await Promise.all(this.elements.map(async (element) => element.play()));
  }

  pause(): void {
    if (!this.clock.running) return;
    this.clock.pause(performance.now());
    for (const element of this.elements) element.pause();
  }

  seek(timeMs: number): void {
    const now = performance.now();
    this.clock.seek(timeMs, now);
    this.align(this.clock.timeAt(now));
  }

  setRate(rate: number): void {
    this.clock.setRate(rate, performance.now());
    for (const element of this.elements) element.playbackRate = rate;
  }

  setMuted(position: number, muted: boolean): void {
    if (muted) this.muted.add(position);
    else this.muted.delete(position);
    this.applyAudibility();
  }

  setSolo(position: number | null): void {
    this.solo = position;
    this.applyAudibility();
  }

  keepInSync(): void {
    if (!this.clock.running) return;
    const expected = this.timeMs() / 1000;
    for (const element of this.elements) {
      if (Math.abs(element.currentTime - expected) > DRIFT_TOLERANCE_S) element.currentTime = expected;
    }
  }

  dispose(): void {
    this.pause();
    for (const element of this.elements) {
      element.removeAttribute('src');
      element.load();
    }
    for (const url of this.urls) URL.revokeObjectURL(url);
  }

  private applyAudibility(): void {
    this.elements.forEach((element, position) => {
      element.muted = this.solo === null ? this.muted.has(position) : this.solo !== position;
    });
  }

  private align(timeMs: number): void {
    for (const element of this.elements) element.currentTime = timeMs / 1000;
  }
}
