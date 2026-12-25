import type { TestBot } from "../lib/bots/bot";
import type { LeakIndex } from "../lib/console-leaks";
import { auditConsole, isModlEntry, rawFormattingKind, type ConsoleAudit, type RawFormattingKind } from "../lib/console-policy";
import { PlayerCommands } from "../lib/contract";
import { parseEntries, type ConsoleEntry } from "../lib/log-entries";
import { parseOutput, timestampKey } from "../lib/logs";
import { errorMessage } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { GUI_UNAVAILABLE } from "./mod-servers";
import { needsMenus, quitAndAwaitLeft } from "./support";

const BOOT_GRACE_NS = 20_000_000_000n;
const MENU_TIMEOUT_MS = 8000;

const CANARY_TIMESTAMP = "2026-01-01T00:00:00.000000000Z";

const RAW_FORMATTING_CANARIES: readonly { name: string; line: string; kind: RawFormattingKind | null }[] = [
  { name: "a modl line with a section sign code", line: "[12:00:00 INFO]: [modl] §cPlayer not found", kind: "section-sign" },
  { name: "a modl line with a section sign code inside ANSI colors", line: "[12:00:00 INFO]: [modl] \u001b[0;31;1m§cAlert\u001b[m", kind: "section-sign" },
  { name: "a modl line with an untranslated ampersand code", line: "[12:00:00 INFO]: [modl] &cPlayer not found", kind: "ampersand-code" },
  { name: "a modl line with chained ampersand codes", line: "[12:00:00 INFO]: [modl] &8[Intercept] &fSteve: hello", kind: "ampersand-code" },
  { name: "a plain modl line", line: "[12:00:00 INFO]: [modl] Player not found", kind: null },
  { name: "a Fabric modl line with an untranslated ampersand code", line: "[12:00:00] [Server thread/INFO]: [modl] &cPlayer not found", kind: "ampersand-code" },
  { name: "a plain Fabric modl line", line: "[12:00:00] [Server thread/INFO]: [modl] Player not found", kind: null },
  { name: "a modl line with a query string", line: "[12:00:00 INFO]: [modl] Release notes: https://example.com/notes?tab=1&lang=en&a=b", kind: null },
  { name: "a server kick log with a section sign code", line: "[12:00:00 INFO]: Steve lost connection: §cYou are banned", kind: null },
  { name: "a Paper 1.8.8 pre-login kick log with a section sign code", line: "[12:00:00 INFO]: com.mojang.authlib.GameProfile@7626d753[id=0ff11501-0000-0000-0000-000000000000,name=Steve,properties={},legacy=false] (/10.231.40.128:51350) lost connection: §cYou have been permanently banned", kind: null },
  { name: "a modl line naming a lost connection with a section sign code", line: "[12:00:00 INFO]: [modl] Steve (/10.0.0.1:1) lost connection: §cbanned", kind: "section-sign" },
  { name: "a chat line with an ampersand code", line: "[12:00:00 INFO]: <Steve> &cnot a modl line", kind: null },
];

function canaryKinds(line: string): (RawFormattingKind | null)[] {
  return parseEntries(parseOutput(`${CANARY_TIMESTAMP} ${line}`)).map(rawFormattingKind);
}

const PROMPT_REDRAW_CANARIES: readonly { line: string; level: ConsoleEntry["level"]; modl: boolean }[] = [
  { line: "\u001b[m>\r \r08:41:06 [\u001b[0;34;1mINFO\u001b[m] [modl] API key generated.", level: "INFO", modl: true },
  { line: "\u001b[m>>\r \r08:45:48 [\u001b[0;31;1mSEVERE\u001b[m] java.lang.NullPointerException", level: "ERROR", modl: false },
  { line: "\u001b[m>>>\r \r08:45:49 [WARNING] [modl] Refused /glist\r", level: "WARN", modl: true },
];

function promptRedrawEntries(): ConsoleEntry[] {
  return parseEntries(parseOutput(PROMPT_REDRAW_CANARIES.map((canary) => `${CANARY_TIMESTAMP} ${canary.line}`).join("\n")));
}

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
    const answer = await bot.runCommand(command, { expect: GUI_UNAVAILABLE, timeoutMs: MENU_TIMEOUT_MS });
    t.note(`${command}: ${answer.map((message) => message.text).join(" / ")}`);
  }
  if (bot.readWindow()) bot.closeWindow();
}

export const consoleAllowlist = defineScenario({
  name: "console-allowlist",
  description: "the Minecraft consoles show only expected modl lines during up and during play, and no output from the bundled server libraries",
  topologies: ["standalone", "network", "network-bungee", "remote"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    await t.step("the console policy recognizes raw formatting codes", () => {
      for (const canary of RAW_FORMATTING_CANARIES) {
        const kinds = canaryKinds(canary.line);
        t.check(`${canary.name}: ${canary.kind ?? "no raw formatting"}`, kinds.length === 1 && kinds[0] === canary.kind, kinds);
      }
    });

    await t.step("console lines behind a redrawn prompt are their own entries", () => {
      const entries = promptRedrawEntries();
      t.check("one entry per prompted line", entries.length === PROMPT_REDRAW_CANARIES.length, entries);
      PROMPT_REDRAW_CANARIES.forEach((canary, index) => {
        const entry = entries[index];
        t.check(`${canary.level} ${canary.modl ? "modl" : "server"} line after a prompt redraw`, entry?.level === canary.level && isModlEntry(entry) === canary.modl, entry);
      });
    });

    const leaks = await t.step("the server library packages are indexed from the plugin jar", async () => {
      const index = await t.env.leakIndex();
      t.evidence("server-only packages", index.packages.size);
      t.check("the plugin jar carries the server payload", index.packages.size > 0);
      return index;
    });

    await t.step("boot consoles show only expected modl lines", async () =>
      auditServers(t, leaks, "boot", async (server) => bootWindow(t, await t.env.entries(server))),
    );

    await t.step("player activity adds no unexpected modl lines", async () => {
      const marks = await t.env.markAll();
      const bot = await t.bot(t.playerName("Quiet"));
      const other = await t.bot(t.playerName("Calm"));
      await bot.runCommand(`hello from ${bot.username}`, { timeoutMs: 3000 });
      for (const menu of [PlayerCommands.standing, PlayerCommands.report(other.username)]) {
        await useMenu(t, bot, menu);
      }
      for (const player of [bot, other]) await quitAndAwaitLeft(t, player.username);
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
