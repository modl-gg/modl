const OPUS_TYPE = 'audio/ogg; codecs=opus';
const DRIFT_TOLERANCE_S = 0.08;

export function canPlayOggOpus(): boolean {
  if (typeof document === 'undefined') return false;
  return document.createElement('audio').canPlayType(OPUS_TYPE) !== '';
}

export class VoicePlayback {
  private readonly elements: HTMLAudioElement[];
  private readonly urls: string[];
  private readonly durationMs: number;
  private startedAt = 0;
  private offsetMs = 0;
  private playing = false;
  private rate = 1;
  private readonly muted = new Set<number>();
  private solo: number | null = null;

  constructor(tracks: readonly Uint8Array<ArrayBuffer>[], durationMs: number) {
    this.durationMs = durationMs;
    this.urls = tracks.map((track) => URL.createObjectURL(new Blob([track], { type: OPUS_TYPE })));
    this.elements = this.urls.map((url) => {
      const element = new Audio(url);
      element.preload = 'auto';
      element.preservesPitch = true;
      return element;
    });
  }

  get isPlaying(): boolean {
    return this.playing;
  }

  timeMs(): number {
    if (!this.playing) return this.offsetMs;
    const elapsed = this.offsetMs + (performance.now() - this.startedAt) * this.rate;
    if (elapsed >= this.durationMs) {
      this.pause();
      this.offsetMs = this.durationMs;
      return this.durationMs;
    }
    return elapsed;
  }

  async play(): Promise<void> {
    if (this.offsetMs >= this.durationMs) this.offsetMs = 0;
    this.align(this.offsetMs);
    this.startedAt = performance.now();
    this.playing = true;
    await Promise.all(this.elements.map(async (element) => element.play()));
  }

  pause(): void {
    if (!this.playing) return;
    this.offsetMs = Math.min(this.durationMs, this.offsetMs + (performance.now() - this.startedAt) * this.rate);
    this.playing = false;
    for (const element of this.elements) element.pause();
  }

  seek(timeMs: number): void {
    const target = Math.max(0, Math.min(this.durationMs, timeMs));
    this.offsetMs = target;
    this.startedAt = performance.now();
    this.align(target);
  }

  setRate(rate: number): void {
    const now = this.timeMs();
    this.rate = rate;
    this.offsetMs = now;
    this.startedAt = performance.now();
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
    if (!this.playing) return;
    const expected = this.timeMs() / 1000;
    for (const element of this.elements) {
      if (Math.abs(element.currentTime - expected) > DRIFT_TOLERANCE_S) element.currentTime = expected;
    }
  }

  dispose(): void {
    this.playing = false;
    for (const element of this.elements) {
      element.pause();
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
