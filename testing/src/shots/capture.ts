import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { availableParallelism } from "node:os";
import { join } from "node:path";
import type { Browser, BrowserContext, ConsoleMessage, Page, Request, Response, Route } from "playwright-core";
import { currentSignal, throwIfCancelled } from "../lib/cancellation";
import { SETUP_STEPS } from "../lib/panel/setup-choices";
import { HttpStatus, type SessionCredentials } from "../lib/panel/http";
import type { Logger } from "../lib/log";
import { localeLookup } from "../lib/panel/panel-locale";
import { errorMessage, sleep } from "../lib/util";
import { launchChromium } from "../video/studio/chromium";
import type { ShotsBackend } from "./backend";
import { ClockGate } from "./clock-gate";
import { ImageComparer } from "./compare";
import { VIRTUAL_NOW } from "./dataset";
import { relay } from "./page-relay";
import { SHOTS_ASSETS } from "./paths";
import { blockersAfterWaiting, READY_PROBE } from "./ready";
import { SCREENS_THAT_POLL, SCREENS_WITH_A_PERMANENT_SPINNER, SETUP_CODE_SCREEN, setupScreenId, shotFile, STABLE_TEXT, VARIANTS, type Screen, type ScreenAccess, type ScreenContext, type StableText, type Variant } from "./screens";
import { PageLog, watchedPicture, type Attempt, type Look } from "./watched-picture";

const DESKTOP = { width: 1440, height: 900 } as const;
export const MOBILE = { width: 390, height: 844 } as const;
const SESSION_KEY_STORAGE = "modl.sessionKey";
const HEADS_HOST = "mc-heads.net";
const READY_TIMEOUT_MS = 15_000;
const WATCH_MS = 800;
const POLLING_WATCH_MS = 2800;
const NAVIGATION_TIMEOUT_MS = 45_000;
const FREEZE_CSS = [
  "*,*::before,*::after{animation-duration:0s!important;animation-delay:0s!important;animation-iteration-count:1!important;",
  "transition-duration:0s!important;transition-delay:0s!important;caret-color:transparent!important;scroll-behavior:auto!important}",
].join("");
const BUSY_SELECTOR = ".animate-spin, .animate-pulse";

export interface Shot {
  screen: string;
  variant: Variant;
  file: string;
  problems: string[];
}

export interface CaptureOptions {
  outDir: string;
  only: string | null;
}

function initScript(sessionKey: string | null): string {
  const storeKey = sessionKey === null ? "" : `try{localStorage.setItem(${JSON.stringify(SESSION_KEY_STORAGE)},${JSON.stringify(sessionKey)})}catch(e){}`;
  const freeze = `(function(){var s=document.createElement('style');s.textContent=${JSON.stringify(FREEZE_CSS)};(document.head||document.documentElement).appendChild(s);})();`;
  return `${storeKey}if(document.documentElement){${freeze}}else{document.addEventListener('DOMContentLoaded',function(){${freeze}});}`;
}

function headFile(url: string): string {
  return join(SHOTS_ASSETS, "heads", `${createHash("sha256").update(url).digest("hex").slice(0, 24)}.png`);
}

export class ShotBrowser {
  private readonly browser: Browser;
  private readonly backend: ShotsBackend;
  private readonly blocked = new Set<string>();
  private readonly signal = currentSignal();
  private readonly closeOnAbort = (): void => void this.browser.close();

  private constructor(browser: Browser, backend: ShotsBackend) {
    this.browser = browser;
    this.backend = backend;
    this.signal?.addEventListener("abort", this.closeOnAbort, { once: true });
  }

  static async open(backend: ShotsBackend): Promise<ShotBrowser> {
    throwIfCancelled();
    const panelAddress = `--host-resolver-rules=MAP ${new URL(backend.origin).host} ${new URL(backend.baseUrl).host}`;
    return new ShotBrowser(await launchChromium({ args: ["--hide-scrollbars", "--font-render-hinting=none", panelAddress] }), backend);
  }

  blockedHosts(): string[] {
    return [...this.blocked].sort();
  }

  async context(variant: Variant, credentials: SessionCredentials | null): Promise<BrowserContext> {
    const mobile = variant.device === "mobile";
    const context = await this.browser.newContext({
      viewport: mobile ? MOBILE : DESKTOP,
      deviceScaleFactor: mobile ? 2 : 1,
      isMobile: mobile,
      hasTouch: mobile,
      colorScheme: variant.scheme,
      reducedMotion: "reduce",
      locale: "en-US",
      timezoneId: "UTC",
      serviceWorkers: "block",
    });
    await context.clock.setFixedTime(VIRTUAL_NOW);
    await context.addInitScript({ content: initScript(credentials?.sessionKey ?? null) });
    if (credentials !== null) {
      const url = new URL(this.backend.origin);
      await context.addCookies(Object.entries(credentials.cookies).map(([name, value]) => ({ name, value, domain: url.hostname, path: "/" })));
    }
    await context.route("**/*", async (route) => this.handle(route));
    return context;
  }

  private async handle(route: Route): Promise<void> {
    const url = new URL(route.request().url());
    if (url.origin === this.backend.origin) {
      await route.continue();
      return;
    }
    if (url.hostname === HEADS_HOST) {
      await this.serveHead(route, url.toString());
      return;
    }
    this.blocked.add(url.hostname);
    await route.abort("blockedbyclient");
  }

  private async serveHead(route: Route, url: string): Promise<void> {
    const file = headFile(url);
    if (existsSync(file)) {
      await route.fulfill({ status: 200, contentType: "image/png", body: readFileSync(file) });
      return;
    }
    try {
      const response = await route.fetch();
      const body = await response.body();
      if (response.ok()) {
        mkdirSync(join(SHOTS_ASSETS, "heads"), { recursive: true });
        writeFileSync(file, body);
      }
      await route.fulfill({ response, body });
    } catch {
      await route.abort("failed");
    }
  }

  async close(): Promise<void> {
    this.signal?.removeEventListener("abort", this.closeOnAbort);
    await this.browser.close();
  }
}

const REPLACE_TEXT = `(rules) => {
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  const patterns = rules.map((rule) => ({ pattern: new RegExp(rule.source, rule.flags), replacement: rule.replacement }));
  for (let node = walker.nextNode(); node !== null; node = walker.nextNode()) {
    const text = node.nodeValue ?? "";
    const trimmed = text.trim();
    for (const rule of patterns) {
      if (rule.pattern.global) node.nodeValue = node.nodeValue.replace(rule.pattern, rule.replacement);
      else if (rule.pattern.test(trimmed)) node.nodeValue = text.replace(trimmed, rule.replacement);
    }
  }
}`;

async function stabilizeText(page: Page, rules: readonly StableText[]): Promise<void> {
  if (rules.length === 0) return;
  const serialized = rules.map((rule) => ({ source: rule.pattern.source, flags: rule.pattern.flags, replacement: rule.replacement }));
  await page.evaluate(`(${REPLACE_TEXT})(${JSON.stringify(serialized)})`);
}

class PageWatch {
  readonly log = new PageLog();
  readonly inFlight = new Set<Request>();
  private readonly page: Page;

  constructor(page: Page) {
    this.page = page;
    page.on("pageerror", this.onError);
    page.on("console", this.onConsole);
    page.on("response", this.onResponse);
    page.on("request", this.onRequest);
    page.on("requestfinished", this.onSettled);
    page.on("requestfailed", this.onSettled);
  }

  close(): void {
    this.page.off("pageerror", this.onError);
    this.page.off("console", this.onConsole);
    this.page.off("response", this.onResponse);
    this.page.off("request", this.onRequest);
    this.page.off("requestfinished", this.onSettled);
    this.page.off("requestfailed", this.onSettled);
  }

  private readonly onError = (error: Error): void => {
    this.log.pageError(error.message);
  };

  private readonly onConsole = (message: ConsoleMessage): void => {
    this.log.consoleMessage(message.type(), message.text());
  };

  private readonly onResponse = (response: Response): void => {
    this.log.response(response.status(), response.url());
  };

  private readonly onRequest = (request: Request): void => {
    this.inFlight.add(request);
  };

  private readonly onSettled = (request: Request): void => {
    this.inFlight.delete(request);
  };
}

const RATE_LIMIT_RETAKES = 3;
const UNREADY_RETAKES = 1;
const SETUP_WARM_UP = ["/v1/public/settings", "/v1/public/setup/status", "/v1/panel/auth/me", "/v1/panel/auth/permissions", "/v1/panel/setup"];

interface Target {
  screen: string;
  variant: Variant;
  path: string;
  tab?: string;
}

class Photographer {
  private readonly backend: ShotsBackend;
  private readonly comparer: ImageComparer;
  private readonly outDir: string;
  private readonly clock: ClockGate;
  private readonly text = localeLookup();

  constructor(backend: ShotsBackend, comparer: ImageComparer, outDir: string) {
    this.backend = backend;
    this.comparer = comparer;
    this.outDir = outDir;
    this.clock = new ClockGate(async () => backend.skipRateLimitWindow());
  }

  async shoot(page: Page, target: Target, onPicture: () => void): Promise<Shot> {
    const file = join(this.outDir, shotFile(target.screen, target.variant));
    rmSync(file, { force: true });
    let retakes = 0;
    let rateLimits = 0;
    for (;;) {
      const attempt = await this.clock.capture(async () => this.attempt(page, target, onPicture));
      if (attempt.outcome === "rate-limited" && rateLimits < RATE_LIMIT_RETAKES) {
        rateLimits += 1;
        await this.clock.move();
      } else if (attempt.outcome === "unready" && retakes < UNREADY_RETAKES) {
        retakes += 1;
      } else {
        if (attempt.outcome === "taken") writeFileSync(file, attempt.picture);
        const problems = attempt.outcome === "rate-limited" ? [...attempt.problems, "rate limited on every attempt"] : attempt.problems;
        return { screen: target.screen, variant: target.variant, file: attempt.outcome === "taken" ? file : "", problems };
      }
    }
  }

  private async attempt(page: Page, target: Target, onPicture: () => void): Promise<Attempt> {
    const watch = new PageWatch(page);
    const { log } = watch;
    try {
      await page.goto(`${this.backend.origin}${target.path}`, { waitUntil: "load", timeout: NAVIGATION_TIMEOUT_MS });
      if (target.tab !== undefined) await page.getByRole("tab", { name: this.text(target.tab), exact: true }).click({ timeout: READY_TIMEOUT_MS });
      return await watchedPicture({
        log,
        look: async () => this.look(page, target, watch),
        looksSame: async (before, after) => this.comparer.looksSame(before, after),
        watch: async () => sleep(SCREENS_THAT_POLL.has(target.screen) ? POLLING_WATCH_MS : WATCH_MS),
        onPicture,
      });
    } catch (error) {
      return { outcome: log.isRateLimited() ? "rate-limited" : "failed", problems: [...log.problems, `capture failed: ${errorMessage(error)}`] };
    } finally {
      watch.close();
    }
  }

  private async look(page: Page, target: Target, watch: PageWatch): Promise<Look> {
    const blockers = await blockersAfterWaiting(page, {
      busySelector: SCREENS_WITH_A_PERMANENT_SPINNER.has(target.screen) ? null : BUSY_SELECTOR,
      timeoutMs: READY_TIMEOUT_MS,
      inFlight: watch.inFlight,
      isAbandoned: () => watch.log.isRateLimited(),
    });
    if (blockers.length > 0) return { ready: false, blockers };
    await stabilizeText(page, STABLE_TEXT.get(target.screen) ?? []);
    return { ready: true, picture: await page.screenshot({ animations: "disabled", caret: "hide" }) };
  }
}

function selected(only: string | null, screen: string): boolean {
  return only === null || screen.includes(only);
}

export interface PanelCaptureInput {
  backend: ShotsBackend;
  credentials: SessionCredentials;
  screens: readonly Screen[];
  context: ScreenContext;
}

const PAGES_PER_VARIANT = Math.min(2, Math.max(1, Math.floor(availableParallelism() / VARIANTS.length)));
const PAGES_PER_RELAY = 3;

async function openPage(browser: ShotBrowser, variant: Variant, credentials: SessionCredentials | null): Promise<Page> {
  const context = await browser.context(variant, credentials);
  await context.addInitScript({ content: READY_PROBE });
  return context.newPage();
}

export async function capturePanel(input: PanelCaptureInput, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  const browser = await ShotBrowser.open(input.backend);
  const comparer = await ImageComparer.open();
  const photographer = new Photographer(input.backend, comparer, options.outDir);
  const captureAll = async (variant: Variant, credentials: SessionCredentials | null, screens: readonly Screen[]): Promise<Shot[]> => {
    const waiting = [...screens];
    const opened: Page[] = [];
    const open = async (): Promise<Page> => {
      const page = await openPage(browser, variant, credentials);
      opened.push(page);
      return page;
    };
    const captureWaiting = async (): Promise<Shot[]> =>
      relay(waiting, { limit: PAGES_PER_RELAY, open }, async (page, screen, startNext) => {
        const path = screen.path(input.context);
        return path === null
          ? { screen: screen.id, variant, file: "", problems: ["its data was not found in the dataset"] }
          : photographer.shoot(page, { screen: screen.id, variant, path, ...(screen.tab === undefined ? {} : { tab: screen.tab }) }, startNext);
      });
    const shots = (await Promise.all(Array.from({ length: PAGES_PER_VARIANT }, captureWaiting))).flat();
    await Promise.all(opened.map(async (page) => page.context().close()));
    return shots;
  };
  try {
    const shots: Shot[] = [];
    for (const access of ["owner", "anonymous"] as const satisfies readonly ScreenAccess[]) {
      const screens = input.screens.filter((screen) => screen.access === access && selected(options.only, screen.id));
      if (screens.length === 0) continue;
      logger.info(`capturing ${String(screens.length)} ${access === "owner" ? "panel" : "public"} screens in ${String(VARIANTS.length)} variants, ${String(PAGES_PER_VARIANT * VARIANTS.length)} pages at once`);
      const credentials = access === "owner" ? input.credentials : null;
      shots.push(...(await Promise.all(VARIANTS.map(async (variant) => captureAll(variant, credentials, screens)))).flat());
    }
    const blocked = browser.blockedHosts();
    if (blocked.length > 0) logger.info(`blocked outside requests to ${blocked.join(", ")}`);
    return shots;
  } finally {
    await comparer.close();
    await browser.close();
  }
}

export async function captureSetup(backend: ShotsBackend, options: CaptureOptions, logger: Logger): Promise<Shot[]> {
  const wanted = [SETUP_CODE_SCREEN, ...SETUP_STEPS.map(setupScreenId)].filter((screen) => selected(options.only, screen));
  if (wanted.length === 0) return [];
  logger.info(`capturing ${String(wanted.length)} setup screens in ${String(VARIANTS.length)} variants`);
  const browser = await ShotBrowser.open(backend);
  const comparer = await ImageComparer.open();
  const photographer = new Photographer(backend, comparer, options.outDir);
  const shots: Shot[] = [];
  const take = async (screen: string, path: string, credentials: SessionCredentials | null) => {
    if (!wanted.includes(screen)) return;
    shots.push(...(await Promise.all(VARIANTS.map(async (variant) => {
      const page = await openPage(browser, variant, credentials);
      const shot = await photographer.shoot(page, { screen, variant, path }, () => undefined);
      await page.context().close();
      return shot;
    }))));
  };
  try {
    await take(SETUP_CODE_SCREEN, "/setup", null);
    const instance = backend.instance();
    const code = await instance.latestSetupCode();
    if (code === null) throw new Error("the fresh panel printed no setup code");
    const claimed = await instance.submitClaim(code.code);
    if (claimed.status !== HttpStatus.ok) throw new Error(`the setup claim answered ${String(claimed.status)}: ${claimed.text.slice(0, 200)}`);
    await backend.warmUp(SETUP_WARM_UP);
    for (const step of SETUP_STEPS) {
      await take(setupScreenId(step), `/setup/${step}`, instance.http.credentials());
      await backend.withRateLimitRetry(async () => instance.completeStep(step));
    }
    return shots;
  } finally {
    await comparer.close();
    await browser.close();
  }
}
