import type { Page, Request } from "playwright-core";
import { z } from "zod";
import { errorMessage, sleep } from "../lib/util";

const SHORT_TIMER_MS = 1000;
const POLL_MS = 20;
const QUIET_POLLS = 5;
const PAGE_STATE = z.object({ blockers: z.array(z.string()), changes: z.number() });

export type PageState = z.infer<typeof PAGE_STATE>;

export const READY_PROBE = `(() => {
  if (window.__modlReady) return;
  let fetches = 0;
  let changes = 0;
  const timers = new Set();
  const tracked = async (run) => {
    fetches += 1;
    try { return await run(); } finally { fetches -= 1; changes += 1; }
  };
  const nativeFetch = window.fetch.bind(window);
  window.fetch = (...args) => tracked(() => nativeFetch(...args));
  for (const name of ["json", "text", "arrayBuffer", "blob", "bytes"]) {
    const read = Response.prototype[name];
    if (typeof read === "function") Response.prototype[name] = function (...args) { return tracked(() => read.apply(this, args)); };
  }
  const setTimer = window.setTimeout.bind(window);
  const clearTimer = window.clearTimeout.bind(window);
  window.setTimeout = (handler, delay = 0, ...args) => {
    if (typeof handler !== "function" || Number(delay) > ${String(SHORT_TIMER_MS)}) return setTimer(handler, delay, ...args);
    const id = setTimer(() => { timers.delete(id); changes += 1; handler(...args); }, delay);
    timers.add(id);
    return id;
  };
  window.clearTimeout = (id) => { timers.delete(id); clearTimer(id); };
  new MutationObserver(() => { changes += 1; }).observe(document, { subtree: true, childList: true, attributes: true, characterData: true });
  const visibleImages = () => [...document.images].filter((image) => {
    const box = image.getBoundingClientRect();
    return box.bottom > 0 && box.right > 0 && box.top < innerHeight && box.left < innerWidth;
  });
  window.__modlReady = {
    state: (busySelector) => ({ changes, blockers: [
      ...(document.readyState === "complete" ? [] : ["the document is loading"]),
      ...(fetches === 0 ? [] : [fetches + " unfinished fetches"]),
      ...(timers.size === 0 ? [] : [timers.size + " short timers"]),
      ...(document.fonts.status === "loaded" ? [] : ["fonts"]),
      ...(visibleImages().every((image) => image.complete) ? [] : ["images"]),
      ...(busySelector === null || document.querySelector(busySelector) === null ? [] : ["a spinner or loading placeholder"]),
    ] }),
    decodeImages: async () => { await Promise.all(visibleImages().map((image) => image.decode().catch(() => undefined))); },
  };
})();`;

export interface ReadyWait {
  busySelector: string | null;
  timeoutMs: number;
  inFlight: ReadonlySet<Request>;
  isAbandoned(): boolean;
}

export class QuietPolls {
  private changes = -1;
  private quiet = 0;

  isReady(state: PageState): boolean {
    this.quiet = state.blockers.length === 0 && (this.quiet === 0 || state.changes === this.changes) ? this.quiet + 1 : 0;
    this.changes = state.changes;
    return this.quiet >= QUIET_POLLS;
  }
}

export async function blockersAfterWaiting(page: Page, wait: ReadyWait): Promise<string[]> {
  const deadline = Date.now() + wait.timeoutMs;
  const polls = new QuietPolls();
  for (;;) {
    const state = await currentState(page, wait);
    if (polls.isReady(state)) {
      await page.evaluate("window.__modlReady.decodeImages()");
      return [];
    }
    if (wait.isAbandoned() || Date.now() >= deadline) return state.blockers.length > 0 ? state.blockers : ["the page keeps changing"];
    await sleep(POLL_MS);
  }
}

async function currentState(page: Page, wait: ReadyWait): Promise<PageState> {
  const requested = new Set(wait.inFlight);
  const state = await pageState(page, wait.busySelector);
  for (const request of wait.inFlight) requested.add(request);
  return { ...state, blockers: [...state.blockers, ...[...requested].map((request) => `a request to ${new URL(request.url()).pathname}`)] };
}

async function pageState(page: Page, busySelector: string | null): Promise<PageState> {
  try {
    return PAGE_STATE.parse(await page.evaluate(`window.__modlReady.state(${JSON.stringify(busySelector)})`));
  } catch (error) {
    return { blockers: [`the page did not answer: ${errorMessage(error).split("\n")[0] ?? ""}`], changes: 0 };
  }
}
