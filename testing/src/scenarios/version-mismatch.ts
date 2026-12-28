import { EXPECTED_MODL_LINES, isModlEntry } from "../lib/console-policy";
import { CompatibilityMessages, ConsolePatterns, PlayerCommands } from "../lib/contract";
import { entryText } from "../lib/log-entries";
import { replaceServerKey } from "../lib/server-keys";
import { CONTAINER_PORTS } from "../lib/topologies/compose";
import { patchConnection } from "../lib/topologies/server-files";
import { sleep } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { expectJoinRefused } from "./join-support";
import { awaitCoreStarted, restartWithInstalls } from "./server-update-support";
import {
  awaitConsole,
  needsFixtureAndJarBackend,
  needsUpdateFixture,
  replaceModlFile,
  replaceServerJar,
  RESTART_TIMEOUT_MS,
  RUNS_BY_HAND,
  UPDATE_TIMEOUT_MS,
  withUpdateLab,
} from "./update-support";

const BACKEND = "backend";
const PAPER = "paper";
const PROXY = "proxy";
const MEMBER = "survival";
const STEP_OPTIONS = { timeoutMs: UPDATE_TIMEOUT_MS + RESTART_TIMEOUT_MS, allowConsoleErrors: true } as const;
const REFUSED_BACKGROUND_WINDOW_MS = 75_000;

async function startWithPlugin(t: ScenarioContext, server: string, plugin: "base" | "minor"): Promise<string> {
  t.quitAllBots();
  await t.env.stopGracefully(server);
  await replaceModlFile(t, server, plugin);
  const since = await t.env.log(server).mark();
  await t.env.startExisting(server);
  await t.env.waitForMinecraft(server, since, "none");
  return since;
}

export const versionMismatch = defineScenario({
  name: "version-mismatch",
  description: "older and newer plugins are denied with the remedy, a refused running plugin stays quiet, and a backend rollback heals it without a restart",
  topologies: ["remote"],
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    await withUpdateLab(t, [BACKEND, PAPER], async (lab) => {
      await t.step(
        "the plugin leaves its updates to the owner",
        async () => awaitCoreStarted(t, await restartWithInstalls(t, PAPER, false)),
        STEP_OPTIONS,
      );
      const since = await t.env.log(PAPER).mark();
      const stay = t.playerName("Stay");

      await t.step(
        "a newer server line gates the running older plugin",
        async () => {
          await t.bot(stay);
          await t.env.stopGracefully(BACKEND);
          await replaceServerJar(t, "minor");
          await t.env.startExisting(BACKEND);
          await t.env.waitForPanel();
          await awaitConsole(t, PAPER, CompatibilityMessages.mismatch, since);
          await awaitConsole(t, PAPER, CompatibilityMessages.pluginOlder, since);
          await expectJoinRefused(t, t.playerName("Old"), CompatibilityMessages.playerRefusal);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "the refused plugin keeps chat, commands, and sync quiet",
        async () => {
          const online = await t.bot(stay);
          online.chat("kept while refused");
          await online.runCommand(PlayerCommands.standing);
          await sleep(REFUSED_BACKGROUND_WINDOW_MS);
          const unexpected = (await t.env.entries(PAPER, since))
            .filter((entry) => isModlEntry(entry))
            .map((entry) => entryText(entry))
            .filter((text) => !EXPECTED_MODL_LINES.some((rule) => rule.pattern.test(text)));
          t.check("no unexpected modl lines while refused", unexpected.length === 0, unexpected);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "the older server heals the plugin without a restart",
        async () => {
          await t.env.stopGracefully(BACKEND);
          await lab.restoreData(BACKEND);
          await replaceServerJar(t, "base");
          await t.env.startExisting(BACKEND);
          await t.env.waitForPanel();
          await awaitConsole(t, PAPER, CompatibilityMessages.acceptedAgain, since);
          const boots = await t.env.log(PAPER).find(ConsolePatterns.pluginBooted, since);
          t.check("the plugin did not start again", boots.length === 0, boots.map((line) => line.text));
          const player = await t.bot(t.playerName("Heal"));
          t.check("players can join again", player.connected);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "a newer plugin is denied at startup",
        async () => {
          const startedAt = await startWithPlugin(t, PAPER, "minor");
          await awaitConsole(t, PAPER, CompatibilityMessages.serverOlder, startedAt);
          await expectJoinRefused(t, t.playerName("New"), CompatibilityMessages.playerRefusal);
        },
        STEP_OPTIONS,
      );
    });
  },
});

async function createMemberKey(t: ScenarioContext): Promise<string> {
  const created = await replaceServerKey(t.instance, MEMBER);
  t.evidence("server key", { name: created.name, id: created.id });
  return created.secret;
}

async function joinMember(t: ScenarioContext): Promise<void> {
  const player = await t.bot(t.playerName("Mem"));
  const switches = player.serverSwitches;
  player.chat(PlayerCommands.switchServer(MEMBER));
  await player.awaitServerSwitch(switches);
  t.check(`the player reached ${MEMBER}`, player.connected);
}

export const memberVersionMismatch = defineScenario({
  name: "member-version-mismatch",
  description: "a server behind the proxy with another line degrades while players still join, and recovers after the jar fix",
  topologies: ["network"],
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsUpdateFixture,
  async run(t: ScenarioContext) {
    await withUpdateLab(t, [PROXY, "lobby", MEMBER], async () => {
      await t.step(
        `${MEMBER} joins the network with a server key`,
        async () => {
          const secret = await createMemberKey(t);
          t.quitAllBots();
          await t.env.stopGracefully(MEMBER);
          patchConnection(t.env.server(MEMBER).dataDir, {
            mode: "behind-proxy",
            "remote.url": `http://${PROXY}:${CONTAINER_PORTS.http}`,
            "remote.api-key": secret,
          });
          const since = await t.env.log(MEMBER).mark();
          await t.env.startExisting(MEMBER);
          await t.env.waitForMinecraft(MEMBER, since, "none");
          await awaitConsole(t, MEMBER, ConsolePatterns.memberNetworkConnected, since);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "another line degrades the member and players still join",
        async () => {
          const since = await startWithPlugin(t, MEMBER, "minor");
          await awaitConsole(t, MEMBER, ConsolePatterns.memberDegraded, since);
          await awaitConsole(t, MEMBER, CompatibilityMessages.serverOlder, since);
          await joinMember(t);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "the fixed jar recovers",
        async () => {
          const since = await startWithPlugin(t, MEMBER, "base");
          await awaitConsole(t, MEMBER, ConsolePatterns.memberNetworkConnected, since);
          await joinMember(t);
        },
        STEP_OPTIONS,
      );
    });
  },
});
