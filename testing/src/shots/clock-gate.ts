export class ClockGate {
  private readonly moveClock: () => Promise<void>;
  private capturing = 0;
  private moving: Promise<void> | null = null;
  private lastCaptureEnded: (() => void) | null = null;

  constructor(moveClock: () => Promise<void>) {
    this.moveClock = moveClock;
  }

  async capture<T>(run: () => Promise<T>): Promise<T> {
    while (this.moving !== null) await this.moving;
    this.capturing += 1;
    try {
      return await run();
    } finally {
      this.capturing -= 1;
      if (this.capturing === 0) this.lastCaptureEnded?.();
    }
  }

  async move(): Promise<void> {
    this.moving ??= this.moveOnceIdle().finally(() => {
      this.moving = null;
    });
    await this.moving;
  }

  private async moveOnceIdle(): Promise<void> {
    if (this.capturing > 0) {
      await new Promise<void>((resolve) => {
        this.lastCaptureEnded = resolve;
      });
      this.lastCaptureEnded = null;
    }
    await this.moveClock();
  }
}
