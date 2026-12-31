import { join } from "node:path";
import type { Browser, Page } from "playwright-core";
import { throwIfCancelled } from "../../lib/cancellation";
import { TICK_SECONDS } from "../../lib/duel/aim";
import type { Environment } from "../../lib/environment/environment";
import { sleep } from "../../lib/util";
import { openReplay, replayWorld } from "../../video/scripts/replay-world";
import { launchChromium } from "../../video/studio/chromium";
import { betweenFighters, CameraOperator, eyeOf, turnBetween, viewTowards, type CameraPose } from "./camera";
import type { Scene } from "./scene";
import { sampleAt, type FighterTrack } from "./track";

const POINTER_LOCK_CHANNEL = "chromium";
const VIEWPORT = { width: 1080, height: 640 } as const;
const PIXEL_RATIO = 2;
export const FPS = 20;
const FRAME_MS = 1000 / FPS;
const FOLLOW_PITCH = 20;
const FOLLOW_DISTANCE = 4;
const DISTANCE_PER_NOTCH = 1.1;
const WHEEL_NOTCH = 100 * PIXEL_RATIO;
const DRAG_DEGREES_PER_PIXEL = 0.3;
const DRAGS = 3;
const MOUSE_DEGREES_PER_PIXEL = 0.15;
const LARGEST_MOUSE_STEP = 100;
const WORLD_LOAD_MS = 6000;
const SETTLE_MS = 400;
const SEEK_KEYS = [
  { key: "PageUp", stepMs: 10_000 },
  { key: "ArrowRight", stepMs: 5000 },
  { key: "Shift+ArrowRight", stepMs: 50 },
] as const;

interface Spot {
  readonly x: number;
  readonly y: number;
}

async function drawnFrame(page: Page): Promise<void> {
  await page.evaluate("new Promise((drawn) => requestAnimationFrame(() => requestAnimationFrame(drawn)))");
}

class ViewerMouse {
  private at: Spot = { x: 0, y: 0 };
  private owed: Spot = { x: 0, y: 0 };
  private readonly page: Page;

  constructor(page: Page) {
    this.page = page;
  }

  async place(spot: Spot): Promise<void> {
    this.at = spot;
    await this.page.mouse.move(spot.x, spot.y);
  }

  async moveBy(x: number, y: number): Promise<void> {
    const dx = Math.round(x + this.owed.x);
    const dy = Math.round(y + this.owed.y);
    this.owed = { x: x + this.owed.x - dx, y: y + this.owed.y - dy };
    const steps = Math.max(1, Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / LARGEST_MOUSE_STEP));
    const from = this.at;
    for (let step = 1; step <= steps; step++) {
      if (step > 1) await drawnFrame(this.page);
      await this.place({ x: from.x + Math.round((dx * step) / steps), y: from.y + Math.round((dy * step) / steps) });
    }
  }
}

export interface Shoot {
  readonly environment: Environment;
  readonly replayId: string;
  readonly target: string;
  readonly tracks: readonly FighterTrack[];
  readonly scene: Scene;
  readonly framesDir: string;
}

async function openBrowser(): Promise<Browser> {
  return launchChromium({ channel: POINTER_LOCK_CHANNEL });
}

export async function requireBrowser(): Promise<void> {
  await (await openBrowser()).close();
}

async function signIn(browser: Browser, environment: Environment): Promise<Page> {
  const context = await browser.newContext({ viewport: VIEWPORT, deviceScaleFactor: PIXEL_RATIO, colorScheme: "dark" });
  const credentials = environment.instance.http.credentials();
  const domain = new URL(environment.instance.baseUrl).hostname;
  await context.addInitScript({ content: `try{localStorage.setItem("modl.sessionKey",${JSON.stringify(credentials.sessionKey ?? "")})}catch(e){}` });
  await context.addCookies(Object.entries(credentials.cookies).map(([name, value]) => ({ name, value, domain, path: "/" })));
  return context.newPage();
}

async function seekTo(page: Page, timeMs: number): Promise<number> {
  await replayWorld(page).focus();
  await page.keyboard.press("Home");
  let left = Math.round(timeMs / SEEK_KEYS[2].stepMs) * SEEK_KEYS[2].stepMs;
  const reached = left;
  for (const { key, stepMs } of SEEK_KEYS) {
    for (; left >= stepMs; left -= stepMs) await page.keyboard.press(key);
  }
  await sleep(SETTLE_MS);
  return reached;
}

async function takeCamera(page: Page, mouse: ViewerMouse, target: FighterTrack, spot: CameraPose["at"], timeMs: number, tracks: readonly FighterTrack[]): Promise<CameraPose> {
  const eye = eyeOf(target, timeMs);
  const follow = viewTowards(spot, eye);
  const world = await replayWorld(page).boundingBox();
  if (world === null) throw new Error("the replay world is not visible");
  const center = { x: Math.round(world.x + world.width / 2), y: Math.round(world.y + world.height / 2) };
  const turn = turnBetween(sampleAt(target, timeMs).yaw, follow.yaw);
  for (let drag = 0; drag < DRAGS; drag++) {
    await mouse.place(center);
    await page.mouse.down();
    await mouse.moveBy(turn / DRAGS / DRAG_DEGREES_PER_PIXEL, (follow.pitch - FOLLOW_PITCH) / DRAGS / DRAG_DEGREES_PER_PIXEL);
    await page.mouse.up();
  }
  const notches = Math.round(Math.log(follow.distance / FOLLOW_DISTANCE) / Math.log(DISTANCE_PER_NOTCH));
  for (let notch = 0; notch < Math.abs(notches); notch++) {
    await page.mouse.wheel(0, Math.sign(notches) * WHEEL_NOTCH);
    await drawnFrame(page);
  }
  await sleep(SETTLE_MS);
  await page.keyboard.press("w");
  await sleep(SETTLE_MS);
  await mouse.place(center);
  await sleep(SETTLE_MS);
  const middle = viewTowards(spot, betweenFighters(tracks, timeMs));
  await mouse.moveBy(turnBetween(follow.yaw, middle.yaw) / MOUSE_DEGREES_PER_PIXEL, (middle.pitch - follow.pitch) / MOUSE_DEGREES_PER_PIXEL);
  return { at: spot, yaw: middle.yaw, pitch: middle.pitch };
}

export async function film({ environment, replayId, target, tracks, scene: { clip, spot }, framesDir }: Shoot): Promise<void> {
  const browser = await openBrowser();
  try {
    const page = await signIn(browser, environment);
    await openReplay(page, environment.instance.baseUrl, replayId);
    const dialog = page.getByRole("dialog").last();
    const startMs = await seekTo(page, clip.startMs);
    const followed = tracks.find(({ name }) => name === target);
    if (followed === undefined) throw new Error(`${target} is not in the replay`);
    const mouse = new ViewerMouse(page);
    const pose = await takeCamera(page, mouse, followed, spot, startMs, tracks);
    await sleep(WORLD_LOAD_MS);
    const now = Date.now();
    await page.clock.install({ time: now });
    await page.clock.pauseAt(now + 1000);
    await page.keyboard.press("k");
    const operator = new CameraOperator(pose, tracks);
    let last = { yaw: pose.yaw, pitch: pose.pitch };
    const frames = Math.round((clip.endMs - startMs) / FRAME_MS);
    for (let frame = 0; frame < frames; frame++) {
      throwIfCancelled();
      const next = operator.tick(startMs + frame * TICK_SECONDS * 1000);
      await mouse.moveBy((next.yaw - last.yaw) / MOUSE_DEGREES_PER_PIXEL, (next.pitch - last.pitch) / MOUSE_DEGREES_PER_PIXEL);
      last = next;
      await page.clock.runFor(FRAME_MS);
      await dialog.screenshot({ path: join(framesDir, `frame-${String(frame).padStart(4, "0")}.png`), animations: "allow", caret: "hide" });
    }
  } finally {
    await browser.close();
  }
}
