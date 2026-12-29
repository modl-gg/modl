import type { TestBot, WindowSlot } from "../../lib/bot/bot";
import { ConsoleCommands, StaffMessages } from "../../lib/contract/contract";
import { escapeRegExp, sleep } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";

export async function awaitHotbarSlot(t: ScenarioContext, bot: TestBot, pattern: RegExp, timeoutMs = 15_000): Promise<WindowSlot> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const slot = bot.findHotbarSlot(pattern);
    if (slot) return slot;
    await sleep(250);
  }
  t.evidence(`${bot.username} hotbar`, { hotbar: bot.hotbar().map((slot) => slot.customName ?? slot.displayName), openWindow: bot.readWindow()?.title ?? null });
  return t.fail(`${bot.username} has no hotbar item matching ${pattern.toString()} after ${timeoutMs}ms`);
}

export async function awaitVisibility(bot: TestBot, other: string, visible: boolean, timeoutMs = 10_000): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (bot.canSee(other) === visible) return true;
    await sleep(250);
  }
  return bot.canSee(other) === visible;
}

export async function staffListShowsVanished(t: ScenarioContext, player: string): Promise<boolean | null> {
  const result = await t.consoleRun(ConsoleCommands.staffList, { server: t.coreServer, expect: new RegExp(escapeRegExp(player)), timeoutMs: 6000 });
  const entry = result.lines.find((line) => line.includes(player));
  return entry === undefined ? null : StaffMessages.staffListVanishTag.test(entry);
}

export async function awaitStaffListVanished(t: ScenarioContext, player: string, vanished: boolean, timeoutMs = 10_000): Promise<boolean | null> {
  const deadline = Date.now() + timeoutMs;
  let shown = await staffListShowsVanished(t, player);
  while (shown !== vanished && Date.now() < deadline) shown = await staffListShowsVanished(t, player);
  return shown;
}
