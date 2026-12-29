import { HttpStatus } from "../lib/panel/http";

const MAX_CHANGES = 3;
const BLOCKED_REQUEST = "ERR_BLOCKED_BY_CLIENT";

export class PageLog {
  private readonly found: string[] = [];
  private limited = false;

  get problems(): string[] {
    return this.found.filter((problem) => !problem.includes(BLOCKED_REQUEST));
  }

  isRateLimited(): boolean {
    return this.limited;
  }

  pageError(message: string): void {
    this.found.push(`page error: ${message}`);
  }

  consoleMessage(type: string, text: string): void {
    if (type === "error" && !text.startsWith("Failed to load resource")) this.found.push(`console error: ${text.slice(0, 300)}`);
  }

  response(status: number, url: string): void {
    if (status === HttpStatus.tooManyRequests) this.limited = true;
    const pathname = new URL(url).pathname;
    const missingAsset = status === HttpStatus.notFound && !pathname.startsWith("/v1/");
    if (status >= 500 || missingAsset) this.found.push(`HTTP ${String(status)} from ${pathname}`);
  }
}

export type Look = { ready: true; picture: Buffer } | { ready: false; blockers: string[] };

export interface PictureSteps {
  log: PageLog;
  look(): Promise<Look>;
  looksSame(before: Buffer, after: Buffer): Promise<boolean>;
  watch(): Promise<void>;
  onPicture(): void;
}

export type Attempt =
  | { outcome: "taken"; picture: Buffer; problems: string[] }
  | { outcome: "unready" | "rate-limited" | "failed"; problems: string[] };

export async function watchedPicture(steps: PictureSteps): Promise<Attempt> {
  const { log } = steps;
  let last: Buffer | null = null;
  for (let changes = 0; changes <= MAX_CHANGES; changes += 1) {
    const look = await steps.look();
    if (log.isRateLimited()) return { outcome: "rate-limited", problems: log.problems };
    if (!look.ready) {
      const when = last === null ? "the page was not ready" : "the page changed after its picture and was not ready again";
      return { outcome: "unready", problems: [...log.problems, `${when}, so no picture was kept: ${look.blockers.join(", ")}`] };
    }
    if (last !== null && await steps.looksSame(last, look.picture)) return { outcome: "taken", picture: last, problems: log.problems };
    last = look.picture;
    steps.onPicture();
    await steps.watch();
  }
  return { outcome: "unready", problems: [...log.problems, "the page kept changing after its picture, so no picture was kept"] };
}
