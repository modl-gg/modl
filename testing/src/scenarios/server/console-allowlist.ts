import type { TestBot } from "../../lib/bot/bot";
import type { LeakIndex } from "../../lib/console/console-leaks";
import { auditConsole, type ConsoleAudit } from "../../lib/console/console-policy";
import { PlayerCommands } from "../../lib/contract/contract";
import type { ConsoleEntry } from "../../lib/console/log-entries";
import { timestampKey } from "../../lib/console/logs";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { errorMessage, escapeRegExp } from "../../lib/util";
import { needsMenus } from "../framework/applicability";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { quitAndAwaitLeft } from "../join-support";
import { GUI_UNAVAILABLE } from "../mods/mod-servers";

const BOOT_GRACE_NS = 20_000_000_000n;
const MENU_TIMEOUT_MS = 8000;
const OWN_CHAT_TIMEOUT_MS = 3000;

function bootWindow(t: ScenarioContext, entries: readonly ConsoleEntry[]): ConsoleEntry[] {
  const bootedAt = t.env.state.bootedAt;
  if (!bootedAt) return [...entries];
  const limit = timestampKey(bootedAt) + BOOT_GRACE_NS;
  return entries.filter((entry) => timestampKey(entry.ts) <= limit);
}

function reportAudit(t: ScenarioContext, label: string, audit: ConsoleAudit, checkModlLines: boolean): void {
  t.evidence(`${label}: modl lines`, audit.expectedModl.map((finding) => `[${finding.rule ?? ""}] ${finding.text}`));
  t.check(`${label}: no server library output`, audit.noise.length === 0, audit.noise);
  t.check(`${label}: no server warning about modl`, audit.serverNags.length === 0, audit.serverNags);
  t.check(`${label}: no raw formatting codes`, audit.rawFormatting.length === 0, audit.rawFormatting);
  if (checkModlLines) t.check(`${label}: only expected modl lines`, audit.unexpectedModl.length === 0, audit.unexpectedModl);
}

async function auditServers(t: ScenarioContext, leaks: LeakIndex, label: string, select: (server: string) => Promise<ConsoleEntry[]>): Promise<void> {
  for (const server of t.env.consoleServerNames()) {
    reportAudit(t, `${server} ${label}`, auditConsole(server, await select(server), leaks), true);
  }
}

async function useMenu(t: ScenarioContext, bot: TestBot, command: string): Promise<void> {
  if (needsMenus(t.env.state.options) === null) {
    await bot.openWindow(command, MENU_TIMEOUT_MS).catch((error: unknown) => t.note(`${command}: ${errorMessage(error)}`));
  } else {
    const answer = await bot.commandReply(command, GUI_UNAVAILABLE, MENU_TIMEOUT_MS)
      .then((messages) => messages.map((message) => message.text).join(" / "), errorMessage);
    t.note(`${command}: ${answer}`);
  }
  if (bot.readWindow()) bot.closeWindow();
}

export const consoleAllowlist = defineScenario({
  name: "console-allowlist",
  description: "the Minecraft consoles show only expected modl lines during up and during play, and no output from the bundled server libraries",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const leaks = await t.step("the server library packages are indexed from the embedded archive", async () => {
      const index = await t.env.leakIndex();
      t.evidence("server-only packages", index.packages.size);
      t.evidence("indexed jars", index.jars);
      t.check("the archive holds server-only packages", index.packages.size > 0);
      return index;
    });

    await t.step("boot consoles show only expected modl lines", async () =>
      auditServers(t, leaks, "boot", async (server) => bootWindow(t, await t.env.entries(server))),
    );

    await t.step("player activity adds no unexpected modl lines", async () => {
      const marks = await t.env.markAll();
      const bot = await t.bot(t.playerName("Quiet"));
      const other = await t.bot(t.playerName("Calm"));
      const greeting = `hello from ${bot.username}`;
      await bot.commandReply(greeting, new RegExp(escapeRegExp(greeting)), OWN_CHAT_TIMEOUT_MS).catch((error: unknown) => t.note(`${greeting}: ${errorMessage(error)}`));
      for (const menu of [PlayerCommands.standing, PlayerCommands.report(other.username)]) {
        await useMenu(t, bot, menu);
      }
      await quitAndAwaitLeft(t, bot.username, other.username);
      await t.sleep(4000);
      await auditServers(t, leaks, "activity", async (server) => t.env.entries(server, marks[server]));
    });

    await t.step("the complete consoles of the current start carry no server library output", async () => {
      for (const server of t.env.consoleServerNames()) {
        const audit = auditConsole(server, await t.env.entries(server, await t.env.startMark(server)), leaks);
        t.check(`${server} full log: modl lines are read as their own entries`, audit.expectedModl.length + audit.unexpectedModl.length > 0);
        reportAudit(t, `${server} full log`, audit, false);
      }
    });
  },
});
