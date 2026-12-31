import type { Locator, Page, Route } from "playwright-core";
import type { AiStub } from "../../lib/ai/ai-stub";
import { LOGIN_CODE_LINE, loginCodeIn } from "../../lib/contract/contract";
import { HttpStatus, jsonString, type HttpMethod, type HttpResult, type SessionCredentials } from "../../lib/panel/http";
import { localeLookup } from "../../lib/panel/panel-locale";
import { sleep } from "../../lib/util";
import { EXAMPLE_PLAYER, seedPlayers, type SeedPlayer } from "../../seed/dataset";
import type { ShotsBackend } from "../backend";
import type { ShotBrowser } from "../capture";
import { findInJson, JSON_OBJECT } from "../json";
import { VARIANTS } from "../screens";

const STEP_TIMEOUT_MS = 15_000;
const POLL_MS = 200;
const CANCELLED_BY_THE_PAGE = "net::ERR_ABORTED";
export const SETTLE_MS = 1000;
const DESKTOP_DARK = VARIANTS.find((variant) => variant.id === "dark-desktop");

export const INSULT_REPORT = `${EXAMPLE_PLAYER.name} is insulting players`;

export interface Flow {
  name: string;
  run(context: FlowContext): Promise<void>;
}

export interface FlowPanel {
  readonly backend: ShotsBackend;
  readonly owner: SessionCredentials;
  readonly stub: AiStub;
}

export class FlowContext {
  readonly backend: ShotsBackend;
  readonly stub: AiStub;
  readonly t = localeLookup();
  private readonly browser: ShotBrowser;
  private readonly owner: SessionCredentials;
  readonly pages: Page[] = [];
  readonly refused: string[] = [];
  readonly dropped: string[] = [];
  readonly scriptErrors: string[] = [];

  constructor(panel: FlowPanel, browser: ShotBrowser) {
    this.backend = panel.backend;
    this.stub = panel.stub;
    this.owner = panel.owner;
    this.browser = browser;
  }

  async page(signedIn: boolean): Promise<Page> {
    if (DESKTOP_DARK === undefined) throw new Error("the dark desktop variant is missing");
    const context = await this.browser.context(DESKTOP_DARK, signedIn ? this.owner : null);
    const page = await context.newPage();
    page.setDefaultTimeout(STEP_TIMEOUT_MS);
    page.on("dialog", (dialog) => {
      dialog.accept().catch(() => undefined);
    });
    page.on("response", (response) => {
      if (response.status() >= HttpStatus.badRequest) this.refused.push(`${String(response.status())} ${response.request().method()} ${new URL(response.url()).pathname}`);
    });
    page.on("requestfailed", (request) => {
      const url = new URL(request.url());
      const reason = request.failure()?.errorText ?? "no reason";
      if (url.origin === this.backend.origin && reason !== CANCELLED_BY_THE_PAGE) this.dropped.push(`${reason} ${request.method()} ${url.pathname}`);
    });
    page.on("pageerror", (error) => {
      this.scriptErrors.push(error.message.split("\n")[0] ?? "");
    });
    this.pages.push(page);
    return page;
  }

  async close(): Promise<void> {
    await Promise.allSettled(this.pages.map(async (page) => {
      await page.unrouteAll({ behavior: "ignoreErrors" });
      await page.context().close();
    }));
  }

  async open(page: Page, path: string): Promise<void> {
    await page.goto(`${this.backend.origin}${path}`, { waitUntil: "load" });
  }

  async openTicket(page: Page, id: string): Promise<void> {
    await this.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
  }

  async openPlayerWindow(page: Page, player: { uuid: string; name: string }): Promise<Locator> {
    await this.open(page, `/panel?player=${player.uuid}`);
    return page.getByRole("dialog", { name: player.name, exact: true });
  }

  async openReportedClip(page: Page): Promise<Locator> {
    await this.openTicket(page, await this.ticketIdWithSubject(INSULT_REPORT));
    await page.getByRole("button", { name: this.t("ticket.voice.listen"), exact: true }).click();
    return page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
  }

  async api(path: string, method: HttpMethod = "GET", json?: unknown): Promise<HttpResult> {
    const instance = this.backend.instance();
    return this.backend.request(async () => instance.api(path, json === undefined ? { method } : { method, json }));
  }

  async minecraft(path: string, json: unknown): Promise<unknown> {
    const instance = this.backend.instance();
    const result = await this.backend.request(async () => instance.apiWithCredentials(path, { method: "POST", json, auth: "api-key" }));
    if (result.status !== HttpStatus.ok && result.status !== HttpStatus.created) throw new Error(`${path} answered ${String(result.status)}: ${result.text.slice(0, 200)}`);
    return result.json;
  }

  async minecraftProtobuf(path: string, protobuf: Uint8Array): Promise<Uint8Array> {
    const instance = this.backend.instance();
    const result = await this.backend.request(async () => instance.apiWithCredentials(path, { method: "POST", protobuf, auth: "api-key" }));
    if (result.status !== HttpStatus.ok) throw new Error(`${path} answered ${String(result.status)}: ${result.text.slice(0, 200)}`);
    return result.bytes;
  }

  async ticketIdWithSubject(subject: string): Promise<string> {
    const list = await this.api("/v1/panel/tickets?limit=50");
    const ticket = findInJson(list.json, (candidate) => jsonString(candidate, "subject") === subject);
    const id = jsonString(ticket, "id");
    if (id === null) throw new Error(`no ticket with the subject "${subject}"`);
    return id;
  }

  async playerText(uuid: string): Promise<string> {
    return (await this.api(`/v1/panel/players/${encodeURIComponent(uuid)}`)).text;
  }

  async loginCode(email: string, since: string): Promise<string> {
    const line = await this.backend.log.waitFor(LOGIN_CODE_LINE, { since, timeoutMs: STEP_TIMEOUT_MS });
    const code = loginCodeIn(line.text, email);
    if (code === null) throw new Error("the login code line was for another address");
    return code;
  }
}

export function expect(condition: boolean, message: string): void {
  if (!condition) throw new Error(message);
}

export async function visible(locator: Locator): Promise<void> {
  await locator.first().waitFor({ state: "visible" });
}

export async function staysVisible(locator: Locator, message: string): Promise<void> {
  const left = await locator.first().waitFor({ state: "hidden", timeout: SETTLE_MS }).then(() => true, () => false);
  expect(!left, message);
}

export async function choosePunishmentType(context: FlowContext, form: Locator, name: string): Promise<void> {
  await form.getByRole("combobox", { name: context.t("punishment.type"), exact: true }).click();
  await form.page().getByRole("option", { name, exact: true }).click();
}

export async function openHistoryEntry(context: FlowContext, window: Locator, text: string): Promise<Locator> {
  await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
  const entry = window.getByTestId("punishment-entry").filter({ hasText: text }).first();
  await entry.getByRole("button", { name: context.t("common.showMore") }).click();
  return entry;
}

export async function eventually(check: () => Promise<boolean>, message: string): Promise<void> {
  const deadline = Date.now() + STEP_TIMEOUT_MS;
  while (Date.now() < deadline) {
    if (await check()) return;
    await sleep(POLL_MS);
  }
  throw new Error(message);
}

export async function holdsFocus(locator: Locator, within: boolean): Promise<boolean> {
  return (await locator.and(locator.page().locator(within ? ":focus-within" : ":focus")).count()) === 1;
}

export async function saveSettings(page: Page, context: FlowContext): Promise<void> {
  await page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true }).click();
  const refusal = page.locator("li", { hasText: context.t("toast.saveFailed") }).first();
  const settled = page.getByText(context.t("settings.saveBar.unsaved")).waitFor({ state: "hidden" }).then(() => null);
  const refused = refusal.waitFor({ state: "visible" }).then(async () => refusal.innerText());
  settled.catch(() => undefined);
  refused.catch(() => undefined);
  const outcome = await Promise.race([settled, refused]);
  if (outcome !== null) throw new Error(`the save was refused: ${outcome.replace(/\s+/g, " ").trim()}`);
}

export function seedPlayer(name: string): SeedPlayer {
  const player = seedPlayers().find((candidate) => candidate.name === name);
  if (player === undefined) throw new Error(`the seed has no ${name}`);
  return player;
}

export function occurrences(text: string, needle: string): number {
  return text.split(needle).length - 1;
}

export const ONE_PIXEL_PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");

interface PickedFile {
  name: string;
  mimeType: string;
  buffer: Buffer;
}

export async function attachFile(opener: Locator, file: PickedFile): Promise<void> {
  const [chooser] = await Promise.all([opener.page().waitForEvent("filechooser"), opener.click()]);
  await chooser.setFiles(file);
}

function hasPath(path: string): (url: URL) => boolean {
  return (url) => url.pathname === path;
}

async function refuse(route: Route, status: number): Promise<void> {
  await route.fulfill({ status, json: { status, error: "Flow", message: "The flow fails this request" } });
}

export async function failRequests(page: Page, path: string, status: number): Promise<() => Promise<void>> {
  const matches = hasPath(path);
  await page.route(matches, async (route) => refuse(route, status));
  return async () => page.unroute(matches);
}

export async function rewriteAnswers(page: Page, path: string, edit: (answer: Record<string, unknown>) => Record<string, unknown>): Promise<void> {
  await page.route(hasPath(path), async (route) => {
    const response = await route.fetch().catch(() => null);
    if (response === null) await route.abort();
    else await route.fulfill({ response, json: edit(JSON_OBJECT.parse(await response.json())) });
  });
}

async function holdRequests(page: Page, path: string, answer: (route: Route) => Promise<void>): Promise<() => void> {
  let release = (): void => undefined;
  const released = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route(hasPath(path), async (route) => {
    await released;
    await answer(route);
  });
  return () => {
    release();
  };
}

export async function delayRequests(page: Page, path: string): Promise<() => void> {
  return holdRequests(page, path, async (route) => route.continue());
}

export async function failRequestsLater(page: Page, path: string, status: number): Promise<() => void> {
  return holdRequests(page, path, async (route) => refuse(route, status));
}

export async function requestDuring(page: Page, path: string, act: () => Promise<void>): Promise<void> {
  const matches = hasPath(path);
  await Promise.all([page.waitForRequest((request) => matches(new URL(request.url()))), act()]);
}

export async function responseDuring(page: Page, path: string, act: () => Promise<void>): Promise<void> {
  const matches = hasPath(path);
  await Promise.all([page.waitForResponse((response) => matches(new URL(response.url()))), act()]);
}
