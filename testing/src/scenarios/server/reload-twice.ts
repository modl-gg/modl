import type { TestBot } from "../../lib/bot/bot";
import { ConsoleCommands, ConsolePatterns, Endpoints, PlayerNotices, publicPunishmentNotice, punishmentIssued } from "../../lib/contract/contract";
import type { LogMark } from "../../lib/console/logs";
import { reloadUnsupported } from "../framework/applicability";
import { chatSettlesTo } from "../chat-probe";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { viaDropAfterReload } from "../join-support";
import { ownerSession } from "../session-support";

const MUTE_TIMEOUT_MS = 10_000;
const CHAT_INTERVAL_MS = 1000;
const LATE_CHAT_MS = 2000;
const COMMAND_REPLY = new RegExp(`${ConsolePatterns.commandWhileStarting.source}|${ConsolePatterns.modlVersionReply.source}`);

async function chatDuring(t: ScenarioContext, speaker: TestBot, marker: string, work: () => Promise<void>): Promise<number> {
  const finished = new AbortController();
  let sent = 0;
  const keepChatting = async (): Promise<void> => {
    while (!finished.signal.aborted && speaker.connected) {
      speaker.chat(`${marker}-${String(sent)}`);
      sent += 1;
      await t.sleep(CHAT_INTERVAL_MS);
    }
  };
  await Promise.all([keepChatting(), work().finally(() => finished.abort())]);
  return sent;
}

async function commandsAcrossStart(t: ScenarioContext, round: number, since: LogMark): Promise<void> {
  const log = t.env.log(t.coreServer);
  const serverConsole = t.env.console(t.coreServer);
  const early = await serverConsole.run(ConsoleCommands.modlVersion, { expect: COMMAND_REPLY, timeoutMs: 10_000 });
  const bootedBeforeCommand = (await log.find(ConsolePatterns.pluginBooted, since)).length
    > (await log.find(ConsolePatterns.pluginBooted, early.since)).length;
  const booted = await log.waitFor(ConsolePatterns.pluginBooted, {
    since,
    timeoutMs: 240_000,
    requireRunning: true,
    failOn: ConsolePatterns.pluginFailed,
  });
  const late = await serverConsole.run(ConsoleCommands.modlVersion, { expect: ConsolePatterns.modlVersionReply, timeoutMs: 10_000 });
  t.evidence(`reload ${round} commands`, { early: early.matched, booted: booted.text, bootedBeforeCommand, late: late.matched });
  t.check(`reload ${round}: a modl command sent before the core is ready gets the connecting reply`,
    early.matched !== null && (ConsolePatterns.commandWhileStarting.test(early.matched) || bootedBeforeCommand),
    { reply: early.matched, bootedBeforeCommand });
  t.check(`reload ${round}: the same command works once the core is ready`, late.matched !== null, { lines: late.lines });
}

async function reloadOnce(t: ScenarioContext, round: number, speaker: TestBot, marker: string): Promise<number> {
  const log = t.env.log(t.coreServer);
  const since = await log.mark();
  await t.sendReload(t.coreServer);
  await log.waitFor(ConsolePatterns.bukkitReloadComplete, { since, timeoutMs: 120_000, requireRunning: true });
  const sent = await chatDuring(t, speaker, marker, async () => commandsAcrossStart(t, round, since));
  const panelStarted = await log.find(ConsolePatterns.panelStarted, since);
  t.evidence(`reload ${round}: panel start`, panelStarted.map((line) => line.text));
  t.check(`reload ${round}: the embedded panel started again`, panelStarted.length > 0);
  await t.instance.waitHealthy(120_000);
  const setup = await t.instance.anonymousSession().request(Endpoints.setupStatus, { auth: "none" });
  t.check(`reload ${round}: the panel API answers`, setup.status === 200, { status: setup.status });
  return sent;
}

interface MutedPlayer {
  muted: string;
  listener: string;
}

async function muteBesideListener(t: ScenarioContext): Promise<MutedPlayer> {
  const listener = await t.bot(t.playerName("RldL"));
  const muted = await t.bot(t.playerName("RldM"));
  const since = muted.lastSeq;
  await t.consoleExpect(ConsoleCommands.mute(muted.username, "harness reload mute"), punishmentIssued("mute", muted.username));
  await muted.awaitMessage(PlayerNotices.muted, MUTE_TIMEOUT_MS, since);
  t.require(await chatSettlesTo(t, muted, listener, "refused", MUTE_TIMEOUT_MS), `the chat of ${muted.username} is not blocked by the mute`);
  return { muted: muted.username, listener: listener.username };
}

async function droppedByVia(t: ScenarioContext, round: number, bots: readonly TestBot[], reloadedAt: LogMark): Promise<boolean> {
  let dropped = false;
  for (const bot of bots) {
    if (bot.connected) continue;
    const drop = await viaDropAfterReload(t, t.coreServer, bot, reloadedAt);
    t.require(drop !== null, `${bot.username} left during the reload: ${JSON.stringify(bot.status())}`);
    t.note(`reload ${String(round)}: ViaVersion lost its classes and dropped ${bot.username}: ${drop}`);
    dropped = true;
  }
  return dropped;
}

async function mutedAcrossReload(t: ScenarioContext, round: number, muted: TestBot, listener: TestBot, reloadedAt: LogMark): Promise<boolean> {
  const bots = [muted, listener];
  if (await droppedByVia(t, round, bots, reloadedAt)) return false;
  let refused: boolean;
  try {
    refused = await chatSettlesTo(t, muted, listener, "refused", MUTE_TIMEOUT_MS);
  } catch (error) {
    if (await droppedByVia(t, round, bots, reloadedAt)) return false;
    throw error;
  }
  if (!refused && (await droppedByVia(t, round, bots, reloadedAt))) return false;
  t.check(`reload ${String(round)}: the mute is still in force`, refused);
  return true;
}

async function reloadWhileMuted(t: ScenarioContext, round: number, players: MutedPlayer): Promise<boolean> {
  const muted = await t.bot(players.muted);
  const listener = await t.bot(players.listener);
  const reloadedAt = await t.env.log(t.coreServer).mark();
  const since = listener.lastSeq;
  const marker = `held-${String(round)}-${Date.now().toString(36)}`;
  const sent = await reloadOnce(t, round, muted, marker);
  const carried = await mutedAcrossReload(t, round, muted, listener, reloadedAt);
  await t.sleep(LATE_CHAT_MS);
  const heard = listener.messagesSince(since).map((message) => message.text);
  const leaked = heard.filter((text) => text.includes(marker));
  t.check(`reload ${String(round)}: the muted player's chat never reaches another player while modl starts`, leaked.length === 0, { sent, leaked });
  const repeated = heard.filter((text) => publicPunishmentNotice(muted.username, "muted").test(text));
  t.check(`reload ${String(round)}: the mute is not announced again`, repeated.length === 0, repeated);
  return carried;
}

export const reloadTwice = defineScenario({
  name: "reload-twice",
  description: "/reload confirm twice on standalone Paper restarts the embedded panel in the same JVM and keeps it working, and a muted player who stays online is never heard and not announced again",
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  unsupportedBy: reloadUnsupported,
  async run(t: ScenarioContext) {
    await t.step("the owner has a session before reloading", async () => ownerSession(t));
    const players = await t.step("a player is muted while another one listens", async () => muteBesideListener(t), { timeoutMs: 60_000 });
    const stayedInFirst = await t.step("first /reload confirm", async () => reloadWhileMuted(t, 1, players), { timeoutMs: 330_000 });
    const stayedInSecond = await t.step("second /reload confirm", async () => reloadWhileMuted(t, 2, players), { timeoutMs: 330_000 });

    await t.step("players, sessions and the panel work after two reloads", async () => {
      const bot = await t.bot(t.playerName("Rld"));
      const marker = `reload-${Date.now().toString(36)}`;
      await bot.commandReply(marker, new RegExp(marker), 6000);
      const profile = await t.instance.profile();
      t.check("the session from before the reloads is still valid", profile !== null, profile);
    });

    await t.step("the muted player stayed online across a reload", () => {
      if (!stayedInFirst && !stayedInSecond) t.inconclusive("ViaVersion dropped a player in both reloads, so no mute was carried across one");
    });
  },
});
