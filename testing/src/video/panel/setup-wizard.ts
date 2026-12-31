import type { Locator, Page } from "playwright-core";
import { localeLookup } from "../../lib/panel/panel-locale";
import type { Hands, Narrator } from "../studio/pointer";
import type { SpokenClip } from "../studio/segment";

export type WizardScreen =
  | "code"
  | "account"
  | "import"
  | "identity"
  | "address"
  | "email"
  | "servers"
  | "minecraft-account"
  | "staff"
  | "player-addresses"
  | "ai"
  | "replays"
  | "content";

export const WIZARD_TITLE_KEYS: Readonly<Record<WizardScreen, string>> = {
  code: "pages.setup.code.title",
  account: "pages.setup.account.title",
  import: "pages.setup.import.title",
  identity: "pages.setup.identity.title",
  address: "pages.setup.address.title",
  email: "pages.setup.email.title",
  servers: "pages.setup.servers.title",
  "minecraft-account": "pages.setup.minecraftAccount.title",
  staff: "pages.setup.staff.title",
  "player-addresses": "pages.setup.playerAddresses.title",
  ai: "pages.setup.ai.title",
  replays: "pages.setup.replays.title",
  content: "pages.setup.content.title",
};

export const WIZARD_KEYS = {
  ownerEmail: "pages.setup.claim.ownerEmail",
  signInWithPassword: "settings.signIn.password",
  password: "auth.password",
  confirmPassword: "auth.confirmPassword",
  startFresh: "pages.setup.import.startFresh",
  serverName: "settings.general.serverDisplayName",
  panelUrl: "settings.general.panelUrl",
  savePanelUrl: "settings.general.panelUrlSave",
  changePanelUrl: "settings.general.panelUrlConfirm",
  checkPassed: "common.checkPassed",
  noEmail: "pages.setup.email.optionNone",
  serverConnected: "settings.servers.connected",
  noMinecraftAccount: "pages.setup.minecraftAccount.optionNone",
  noStaff: "pages.setup.staff.optionNone",
  lookups: "settings.playerAddresses.choiceTitle",
  noLookups: "settings.playerAddresses.choiceOff",
  noAi: "pages.setup.ai.optionNone",
  replaysOff: "pages.setup.replays.replaysOff",
  replaysOn: "pages.setup.replays.replaysOn",
  recordEveryPlayer: "settings.replays.recordEveryPlayer",
  noAnticheat: "pages.setup.replays.anticheatOff",
  continue: "pages.setup.nav.continue",
  finish: "pages.setup.nav.finish",
  dashboard: "dashboard.title",
} as const;

const RESULT_HOLD_MS = 1000;

export function connectedBadge(): RegExp {
  return new RegExp(`^\\[?${localeLookup()(WIZARD_KEYS.serverConnected)}\\]?$`);
}

export function connectedServer(page: Page, name: string): Locator {
  return page
    .locator("div")
    .filter({ has: page.getByText(name, { exact: true }) })
    .filter({ has: page.getByText(connectedBadge()) })
    .last();
}

export interface WizardCue {
  readonly label?: string;
  readonly say?: SpokenClip;
}

export interface Speaker {
  say(clip: SpokenClip): Promise<void>;
  untilSilent(): Promise<void>;
}

export interface WizardDirection {
  readonly narrator: Narrator;
  readonly speaker?: Speaker;
  readonly cues: Partial<Record<WizardScreen, WizardCue>>;
}

export type ReplayChoice = "off" | "on" | "every player";

export interface WizardObserver {
  entered(screen: WizardScreen): Promise<void>;
  finishing(): void;
}

export interface WizardOwner {
  email: string;
  password: string;
  serverName: string;
}

const STEP_TIMEOUT_MS = 30_000;
const SETTLE_MS = 350;

async function waitEnabled(target: Locator, timeoutMs = STEP_TIMEOUT_MS): Promise<void> {
  await target.waitFor({ state: "visible", timeout: timeoutMs });
  const deadline = Date.now() + timeoutMs;
  while (!(await target.isEnabled())) {
    if (Date.now() > deadline) throw new Error("a control stayed disabled");
    await target.page().waitForTimeout(100);
  }
}

export class SetupWizard {
  private readonly page: Page;
  private readonly hands: Hands;
  private readonly direction: WizardDirection | null;
  private readonly observer: WizardObserver | null;
  private readonly text = localeLookup();

  constructor(page: Page, hands: Hands, direction: WizardDirection | null, observer: WizardObserver | null = null) {
    this.page = page;
    this.hands = hands;
    this.direction = direction;
    this.observer = observer;
  }

  async open(origin: string): Promise<void> {
    await this.page.goto(`${origin}/setup`);
    await this.codeField().waitFor({ timeout: STEP_TIMEOUT_MS });
  }

  async claim(code: string, owner: WizardOwner): Promise<void> {
    await this.enter("code");
    await this.hands.type(this.codeField(), code);
    await this.hands.type(this.page.getByLabel(this.text(WIZARD_KEYS.ownerEmail)), owner.email);
    await this.advance("account");
  }

  async complete(owner: WizardOwner, replays: ReplayChoice, panelUrl: string | null = null): Promise<void> {
    await this.enter("account");
    await this.choose(WIZARD_KEYS.signInWithPassword);
    await this.hands.type(this.page.getByRole("textbox", { name: this.text(WIZARD_KEYS.password), exact: true }), owner.password);
    await this.hands.type(this.page.getByRole("textbox", { name: this.text(WIZARD_KEYS.confirmPassword) }), owner.password);
    await this.advance("import");

    await this.enter("import");
    await this.choose(WIZARD_KEYS.startFresh);
    await this.advance("identity");

    await this.enter("identity");
    await this.hands.replace(this.page.getByLabel(this.text(WIZARD_KEYS.serverName)), owner.serverName);
    await this.advance("address");

    await this.enter("address");
    if (panelUrl !== null) {
      await this.hands.replace(this.page.getByRole("textbox", { name: this.text(WIZARD_KEYS.panelUrl) }), panelUrl);
      await this.hands.click(this.page.getByRole("button", { name: this.text(WIZARD_KEYS.savePanelUrl), exact: true }));
      const confirm = this.page.getByRole("button", { name: this.text(WIZARD_KEYS.changePanelUrl), exact: true });
      if (await confirm.waitFor({ timeout: 5000 }).then(() => true, () => false)) await this.hands.click(confirm);
    }
    await this.page.getByRole("status").getByRole("img", { name: this.text(WIZARD_KEYS.checkPassed), exact: true }).waitFor({ timeout: STEP_TIMEOUT_MS });
    await this.direction?.narrator.hold(RESULT_HOLD_MS);
    await this.advance("email");

    await this.enter("email");
    await this.choose(WIZARD_KEYS.noEmail);
    await this.advance("servers");

    await this.enter("servers");
    await this.page.getByText(connectedBadge()).first().waitFor({ timeout: STEP_TIMEOUT_MS });
    await this.direction?.narrator.hold(RESULT_HOLD_MS);
    await this.advance("minecraft-account");

    await this.enter("minecraft-account");
    await this.choose(WIZARD_KEYS.noMinecraftAccount);
    await this.advance("staff");

    await this.enter("staff");
    await this.choose(WIZARD_KEYS.noStaff);
    await this.advance("player-addresses");

    await this.enter("player-addresses");
    await this.hands.click(this.page.getByRole("combobox", { name: this.text(WIZARD_KEYS.lookups), exact: true }));
    await this.hands.click(this.page.getByRole("option", { name: this.text(WIZARD_KEYS.noLookups), exact: true }));
    await this.advance("ai");

    await this.enter("ai");
    await this.choose(WIZARD_KEYS.noAi);
    await this.advance("replays");

    await this.enter("replays");
    await this.choose(replays === "off" ? WIZARD_KEYS.replaysOff : WIZARD_KEYS.replaysOn);
    if (replays === "every player") await this.hands.click(this.page.getByRole("checkbox", { name: this.text(WIZARD_KEYS.recordEveryPlayer) }));
    await this.choose(WIZARD_KEYS.noAnticheat);
    await this.advance("content");

    await this.enter("content");
    this.observer?.finishing();
    await this.press(WIZARD_KEYS.finish);
    await this.page.waitForURL("**/panel", { timeout: STEP_TIMEOUT_MS });
    await this.page.getByRole("heading", { name: this.text(WIZARD_KEYS.dashboard) }).waitFor({ timeout: STEP_TIMEOUT_MS });
  }

  private codeField(): Locator {
    return this.page.getByLabel(this.text(WIZARD_TITLE_KEYS.code), { exact: true });
  }

  private async enter(screen: WizardScreen): Promise<void> {
    const direction = this.direction;
    if (!direction && !this.observer) return;
    await this.page.getByRole("heading", { level: 1, name: this.text(WIZARD_TITLE_KEYS[screen]), exact: true }).waitFor({ timeout: STEP_TIMEOUT_MS });
    await this.observer?.entered(screen);
    if (!direction) return;
    const cue = direction.cues[screen];
    await direction.narrator.label(cue?.label ?? null);
    if (cue?.say) await direction.speaker?.say(cue.say);
    await direction.narrator.hold(SETTLE_MS);
  }

  private async choose(optionKey: string): Promise<void> {
    await this.hands.click(this.page.getByText(this.text(optionKey), { exact: true }));
  }

  private async advance(next: WizardScreen): Promise<void> {
    await this.press(WIZARD_KEYS.continue);
    await this.page.waitForURL(`**/setup/${next}`, { timeout: STEP_TIMEOUT_MS });
  }

  private async press(buttonKey: string): Promise<void> {
    const control = this.page.getByRole("button", { name: this.text(buttonKey), exact: true });
    await waitEnabled(control);
    await this.direction?.speaker?.untilSilent();
    await this.direction?.narrator.label(null);
    await this.hands.click(control);
  }
}
