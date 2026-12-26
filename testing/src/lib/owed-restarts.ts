export class OwedRestarts {
  private readonly times: Map<string, string>;
  private readonly save: (times: Record<string, string>) => void;

  constructor(times: Readonly<Record<string, string>>, save: (times: Record<string, string>) => void) {
    this.times = new Map(Object.entries(times));
    this.save = save;
  }

  servers(): string[] {
    return [...this.times.keys()];
  }

  since(server: string): string | null {
    return this.times.get(server) ?? null;
  }

  owe(server: string, now: Date = new Date()): void {
    if (this.times.has(server)) return;
    this.times.set(server, now.toISOString());
    this.save(Object.fromEntries(this.times));
  }

  stopped(server: string): void {
    if (this.times.delete(server)) this.save(Object.fromEntries(this.times));
  }
}
