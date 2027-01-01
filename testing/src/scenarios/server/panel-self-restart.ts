import { ConsolePatterns, ConsoleCommands, PlayerNotices, punishmentIssued, UpdateMessages } from "../../lib/contract/contract";
import { runOneShot } from "../../lib/docker/docker";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectJoinRefused } from "../join-support";
import { withRecovery } from "./recovery";

const NETWORK_TOOLS_IMAGE = "node:24-alpine";
export const ONE_SHOT_TIMEOUT_MS = 60_000;
export const SILENCE_NOTICED_MS = 150_000;
export const RESTART_MS = 300_000;
const PROMPT_KICK_MS = 5000;

export async function setLoopback(t: ScenarioContext, state: "up" | "down"): Promise<void> {
  await runOneShot({
    image: NETWORK_TOOLS_IMAGE,
    user: "0:0",
    workdir: "/",
    volumes: [],
    command: ["ip", "link", "set", "lo", state],
    timeoutMs: ONE_SHOT_TIMEOUT_MS,
    networkAdminOf: t.env.server(t.coreServer).container,
  });
}

export const panelSelfRestart = defineScenario({
  name: "panel-self-restart",
  description: "a built-in panel that its own server cannot reach for a minute is restarted alone: the Minecraft server keeps running, a ban right after the restart kicks at once, and joins work again",
  topologies: ["standalone", "network"],
  coverage: COVERAGE.referenceLine,
  async run(t: ScenarioContext) {
    const log = t.env.log(t.coreServer);
    const banned = t.playerName("SrBan");
    await t.step("a player is banned", async () => {
      const kicked = (await t.bot(banned)).awaitDisconnect(30_000);
      await t.consoleExpect(ConsoleCommands.ban(banned, "harness restart ban"), punishmentIssued("ban", banned));
      t.expectMatch("the player is banned", await kicked, PlayerNotices.banned);
    });
    const online = t.playerName("SrLive");
    const live = await t.step("a player is online", async () => t.bot(online));
    const since = await log.mark();

    const reachable = { step: "the panel is reachable again", restore: async () => setLoopback(t, "up"), timeoutMs: ONE_SHOT_TIMEOUT_MS };
    await withRecovery(t, reachable, async (recovery) => {
      await t.step("the panel stops answering its server and is restarted after a minute", async () => {
        await setLoopback(t, "down");
        const noticed = await log.waitFor(ConsolePatterns.panelSilent, { since, timeoutMs: SILENCE_NOTICED_MS });
        t.evidence("notice", noticed.text);
        await setLoopback(t, "up");
        recovery.recovered = true;
        const restarted = await log.waitFor(UpdateMessages.restarted, { since, timeoutMs: RESTART_MS });
        t.evidence("restarted", restarted.text);
        t.check("the player stayed online", live.connected);
        await t.consoleExpect(ConsoleCommands.ban(online, "harness live ban"), punishmentIssued("ban", online));
        const bannedAt = Date.now();
        t.expectMatch("the ban right after the restart kicks the player", await live.awaitDisconnect(PROMPT_KICK_MS), PlayerNotices.banned);
        t.evidence("kicked after ms", Date.now() - bannedAt);
        await t.env.waitForPanel();
      }, { timeoutMs: SILENCE_NOTICED_MS + RESTART_MS, allowConsoleErrors: true });
    });

    await t.step("the Minecraft server was never restarted and logins are checked again", async () => {
      t.check("the server is still running", await t.env.isRunning(t.coreServer));
      const lines = (await log.lines(since)).map((line) => line.text);
      t.check("the server printed no new start", !lines.some((line) => ConsolePatterns.pluginBooted.test(line)), lines.slice(-40));
      await expectJoinRefused(t, banned, PlayerNotices.banned);
      const bot = await t.bot(t.playerName("SrOk"));
      t.check("a clean player joins", bot.connected);
    });
  },
});
