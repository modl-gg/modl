export class PlaybackClock {
  private readonly durationMs: number;
  private offsetMs = 0;
  private startedAt = 0;
  private rate = 1;
  private isRunning = false;

  constructor(durationMs: number) {
    this.durationMs = durationMs;
  }

  get running(): boolean {
    return this.isRunning;
  }

  timeAt(now: number): number {
    if (!this.isRunning) return this.offsetMs;
    return Math.min(this.durationMs, this.offsetMs + (now - this.startedAt) * this.rate);
  }

  start(now: number): void {
    const position = this.timeAt(now);
    this.moveTo(position >= this.durationMs ? 0 : position, now);
    this.isRunning = true;
  }

  pause(now: number): void {
    this.moveTo(this.timeAt(now), now);
    this.isRunning = false;
  }

  seek(timeMs: number, now: number): void {
    this.moveTo(Math.max(0, Math.min(this.durationMs, timeMs)), now);
  }

  setRate(rate: number, now: number): void {
    this.moveTo(this.timeAt(now), now);
    this.rate = rate;
  }

  private moveTo(timeMs: number, now: number): void {
    this.offsetMs = timeMs;
    this.startedAt = now;
  }
}
