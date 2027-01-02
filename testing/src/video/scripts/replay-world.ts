import type { Locator, Page } from "playwright-core";
import { ConsoleCommands, ConsolePatterns, REPLAY_CAPTURE_FAILED, replayCaptured } from "../../lib/contract/contract";
import type { Environment } from "../../lib/environment/environment";

const VIEWER_TIMEOUT_MS = 120_000;
const CAPTURE_TIMEOUT_MS = 90_000;
const REPLAY_PARAM = "replay";

export function replayWorld(page: Page): Locator {
  return page.getByRole("dialog").getByLabel("Replay world", { exact: true });
}

export function replayControl(page: Page, name: string | RegExp): Locator {
  return page.getByRole("dialog").getByRole("button", { name, exact: typeof name === "string" });
}

export async function openReplay(page: Page, origin: string, replayId: string): Promise<void> {
  await page.goto(`${origin}/panel?${REPLAY_PARAM}=${encodeURIComponent(replayId)}`);
  await waitForReplay(page);
}

export async function waitForReplay(page: Page): Promise<void> {
  await replayWorld(page).waitFor({ timeout: VIEWER_TIMEOUT_MS });
  await replayControl(page, "Play").waitFor({ timeout: VIEWER_TIMEOUT_MS });
}

export async function captureReplayOf(environment: Environment, server: string, player: string): Promise<string> {
  const outcome = new RegExp(`${replayCaptured(player).source}|${REPLAY_CAPTURE_FAILED.source}`, "i");
  const result = await environment.console(server).run(ConsoleCommands.replayCapture(player), { expect: outcome, timeoutMs: CAPTURE_TIMEOUT_MS });
  if (!replayCaptured(player).test(result.matched ?? "")) throw new Error(`the replay capture of ${player} failed: ${String(result.matched)}`);
  const line = await environment.log(server).waitFor(ConsolePatterns.replayLink, { since: result.since, timeoutMs: CAPTURE_TIMEOUT_MS });
  const id = ConsolePatterns.replayLink.exec(line.text)?.[1];
  if (id === undefined) throw new Error(`no replay id in ${line.text}`);
  return id;
}
