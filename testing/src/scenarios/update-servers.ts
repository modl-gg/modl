import {
  ConsolePatterns,
  Endpoints,
  ServerRolloutPhases,
  ServerUpdateMessages,
  ServerUpdateProblems,
  ServerUpdateStatuses,
} from "../lib/contract";
import type { LogMark } from "../lib/logs";
import { releaseVersion } from "../lib/release-fixtures";
import type { TopologyName } from "../lib/state";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { memberNames } from "./network-support";
import {
  awaitCoreStarted,
  awaitEveryServerOn,
  awaitPluginVersion,
  awaitReports,
  awaitRestartRequest,
  awaitServers,
  changeRollout,
  expectModlFile,
  expectNoLine,
  hasOwnPanelServer,
  markOf,
  markServers,
  minecraftServers,
  panelHostFirst,
  restartInto,
  restartWithInstalls,
  swapsWhileStopping,
} from "./server-update-support";
import {
  awaitConsole,
  awaitRolledBack,
  awaitRunning,
  currentVersion,
  expectDataIntact,
  expectRolledBackWithRestore,
  expectSessionKept,
  installOffered,
  installWithServers,
  needsFixtureAndJarBackend,
  RESTART_TIMEOUT_MS,
  RUNS_BY_HAND,
  seedBan,
  UPDATE_TIMEOUT_MS,
  updateStatus,
  withUpdateLab,
} from "./update-support";

const STEP_OPTIONS = { timeoutMs: UPDATE_TIMEOUT_MS + RESTART_TIMEOUT_MS, allowConsoleErrors: true } as const;
const EVERY_TOPOLOGY: readonly TopologyName[] = ["standalone", "network", "network-bungee", "remote"];

interface Network {
  early: string;
  late: string;
}

function networkOf(t: ScenarioContext): Network | null {
  const [late, early] = memberNames(t);
  return early === undefined || late === undefined ? null : { early, late };
}

function requireNetwork(t: ScenarioContext): Network {
  return networkOf(t) ?? t.fail(`${t.topology} has no two servers behind a proxy`);
}

async function stopServer(t: ScenarioContext, server: string): Promise<void> {
  t.quitAllBots();
  await t.env.stopGracefully(server);
}

async function restartCoreIntoNewLine(t: ScenarioContext): Promise<LogMark> {
  const since = await restartInto(t, t.coreServer, "minor", hasOwnPanelServer(t) ? "answering" : "ready");
  await awaitRunning(t, "minor");
  await awaitCoreStarted(t, since);
  return since;
}

async function finishAfterKill(t: ScenarioContext, server: string): Promise<LogMark> {
  t.evidence("kill", await t.kill(server));
  if (swapsWhileStopping(t, server)) await expectModlFile(t, server, "base");
  const since = await t.env.log(server).mark();
  await t.start(server);
  if (!swapsWhileStopping(t, server)) return since;
  await expectModlFile(t, server, "base");
  await awaitRestartRequest(t, [server], "patch", new Map([[server, since]]));
  return restartInto(t, server, "patch", "ready");
}

export const updateServersPatch = defineScenario({
  name: "update-servers-patch",
  description: "every server follows a patch of the panel with its next restart, also after a kill and after being offline during the update",
  topologies: EVERY_TOPOLOGY,
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    const offline = networkOf(t)?.late ?? null;
    const online = minecraftServers(t).filter((server) => server !== offline);
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const banned = await t.step("a ban is written before the update", async () => seedBan(t));
      const marks = await markServers(t);

      await t.step(
        "the panel installs the patch and every running server waits for its restart",
        async () => {
          if (offline !== null) await stopServer(t, offline);
          await installOffered(t, lab.mirror, "patch");
          await awaitRunning(t, "patch");
          await awaitRestartRequest(t, online, "patch", marks);
          for (const server of online) await expectModlFile(t, server, "base");
        },
        STEP_OPTIONS,
      );

      await t.step(
        "a killed server still finishes the update",
        async () => {
          const since = await finishAfterKill(t, t.coreServer);
          await expectModlFile(t, t.coreServer, "patch");
          await awaitConsole(t, t.coreServer, ServerUpdateMessages.updated, since);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "a clean restart finishes the update on the other servers",
        async () => {
          for (const server of online.filter((name) => name !== t.coreServer)) {
            const since = await restartInto(t, server, "patch", "ready");
            await awaitConsole(t, server, ServerUpdateMessages.updated, since);
          }
        },
        STEP_OPTIONS,
      );

      if (offline !== null) {
        await t.step(
          "a server that was offline catches up when it starts",
          async () => {
            await t.start(offline);
            await expectModlFile(t, offline, "base");
            await awaitRestartRequest(t, [offline], "patch", marks);
            const since = await restartInto(t, offline, "patch", "ready");
            await awaitConsole(t, offline, ServerUpdateMessages.updated, since);
          },
          STEP_OPTIONS,
        );
      }

      await t.step(
        "every server runs the patch with the data intact",
        async () => {
          await awaitEveryServerOn(t, "patch");
          await expectSessionKept(t);
          await expectDataIntact(t, banned);
        },
        STEP_OPTIONS,
      );
    });
  },
});

async function expectNothingSwitched(t: ScenarioContext, servers: readonly string[]): Promise<void> {
  t.check("the panel still runs the old version", currentVersion(await updateStatus(t)) === releaseVersion("base"));
  for (const server of servers) await expectModlFile(t, server, "base");
}

async function awaitPreparedWithout(t: ScenarioContext, missing: string, marks: ReadonlyMap<string, LogMark>): Promise<void> {
  const prepared = minecraftServers(t).filter((server) => server !== missing);
  const updates = await awaitReports(t, prepared, { status: ServerUpdateStatuses.ready, version: releaseVersion("minor") });
  t.check(`the update waits for ${missing}`, updates.rollout?.phase === ServerRolloutPhases.preparing, updates.rollout);
  t.check("the panel has its own download", updates.rollout?.panelReady === true, updates.rollout);
  for (const server of prepared) await expectNoLine(t, server, ServerUpdateMessages.ready, markOf(marks, server));
}

export const updateServersLine = defineScenario({
  name: "update-servers-line",
  description: "one Update now moves the panel and every server to another version line, and nothing switches before every server is ready",
  topologies: EVERY_TOPOLOGY,
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    const network = networkOf(t);
    const servers = minecraftServers(t);
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const banned = await t.step("a ban is written before the update", async () => seedBan(t));
      const marks = await markServers(t);

      if (network !== null) {
        await t.step(
          "the update waits while a server is offline",
          async () => {
            await stopServer(t, network.late);
            await installWithServers(t, lab.mirror, "minor");
            await awaitPreparedWithout(t, network.late, marks);
            await expectNothingSwitched(t, servers);
            await t.start(network.late);
          },
          STEP_OPTIONS,
        );
      }

      await t.step(
        "every server is ready before any of them may restart into the new version",
        async () => {
          if (network === null) await installWithServers(t, lab.mirror, "minor");
          const allowed = await awaitServers(t, "the restart phase", (updates) => updates.rollout?.phase === ServerRolloutPhases.restarting);
          const prepared: readonly string[] = [ServerUpdateStatuses.ready, ServerUpdateStatuses.restart];
          t.check(
            "every server was ready when the restarts were allowed",
            servers.every((name) => {
              const report = allowed.servers.find((server) => server.name === name)?.update ?? null;
              return report !== null && report.version === releaseVersion("minor") && prepared.includes(report.status);
            }),
            allowed.servers,
          );
          await awaitRestartRequest(t, servers, "minor", marks);
          await expectNothingSwitched(t, servers);
        },
        STEP_OPTIONS,
      );

      const early = network === null ? null : await t.step(
        "a server behind the proxy that restarts first keeps the new version and waits",
        async () => {
          const since = await restartInto(t, network.early, "minor", "answering");
          await awaitPluginVersion(t, network.early, "minor");
          t.check("the panel still runs the old version", currentVersion(await updateStatus(t)) === releaseVersion("base"));
          await expectNoLine(t, network.early, ConsolePatterns.memberNetworkConnected, since);
          return { server: network.early, since };
        },
        STEP_OPTIONS,
      );

      await t.step(
        "the restart of the main server brings the panel to the new version",
        async () => {
          const since = await restartCoreIntoNewLine(t);
          await awaitConsole(t, t.coreServer, ServerUpdateMessages.updated, since);
        },
        STEP_OPTIONS,
      );

      if (early !== null && network !== null) {
        await t.step(
          "the server that restarted first connects by itself, and the last one follows with its restart",
          async () => {
            await awaitConsole(t, early.server, ConsolePatterns.memberNetworkConnected, early.since);
            await awaitConsole(t, early.server, ServerUpdateMessages.updated, early.since);
            await expectModlFile(t, early.server, "minor");
            const since = await restartInto(t, network.late, "minor", "ready");
            await awaitConsole(t, network.late, ServerUpdateMessages.updated, since);
          },
          STEP_OPTIONS,
        );
      }

      await t.step(
        "everything runs the new version with the data intact",
        async () => {
          await awaitEveryServerOn(t, "minor");
          await expectSessionKept(t);
          await expectDataIntact(t, banned);
        },
        STEP_OPTIONS,
      );
    });
  },
});

export const updateServersHold = defineScenario({
  name: "update-servers-hold",
  description: "a server with update_checker.install off holds the update until Continue, and follows once it is switched on again",
  topologies: ["network"],
  coverage: COVERAGE.once,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    const { early, late: held } = requireNetwork(t);
    const minor = releaseVersion("minor");
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const marks = await markServers(t);

      await t.step(
        "the switched-off server holds the update",
        async () => {
          const since = await restartWithInstalls(t, held, false);
          await awaitConsole(t, held, ConsolePatterns.memberNetworkConnected, since);
          await installWithServers(t, lab.mirror, "minor");
          await awaitReports(t, [held], { status: ServerUpdateStatuses.blocked, version: minor, problem: ServerUpdateProblems.turnedOff });
          await awaitPreparedWithout(t, held, marks);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "a restart during the preparation changes nothing",
        async () => {
          await restartInto(t, early, "base", "ready");
          const updates = await awaitReports(t, [early], { status: ServerUpdateStatuses.ready, version: minor });
          t.check("the update still waits", updates.rollout?.phase === ServerRolloutPhases.preparing, updates.rollout);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "Continue without it updates the others",
        async () => {
          const updates = await changeRollout(t, Endpoints.updatesRolloutContinue);
          t.check("the servers may restart", updates.rollout?.phase === ServerRolloutPhases.restarting, updates.rollout);
          await awaitRestartRequest(t, [t.coreServer, early], "minor", marks);
          await restartCoreIntoNewLine(t);
          await restartInto(t, early, "minor", "ready");
          await expectModlFile(t, held, "base");
        },
        STEP_OPTIONS,
      );

      await t.step(
        "the held server follows once it is switched on again",
        async () => {
          const since = await restartWithInstalls(t, held, true);
          await awaitConsole(t, held, ServerUpdateMessages.ready, since);
          await restartInto(t, held, "minor", "ready");
          await awaitEveryServerOn(t, "minor");
        },
        STEP_OPTIONS,
      );
    });
  },
});

export const updateServersCancel = defineScenario({
  name: "update-servers-cancel",
  description: "Cancel stops an update before the restart and returns a server that already runs the new version",
  topologies: ["network"],
  coverage: COVERAGE.referenceLine,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    const { early, late } = requireNetwork(t);
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const banned = await t.step("a ban is written before the update", async () => seedBan(t));
      const marks = await markServers(t);

      const since = await t.step(
        "one server already runs the new version",
        async () => {
          await installWithServers(t, lab.mirror, "minor");
          await awaitRestartRequest(t, minecraftServers(t), "minor", marks);
          const restarted = await restartInto(t, early, "minor", "answering");
          await awaitPluginVersion(t, early, "minor");
          return restarted;
        },
        STEP_OPTIONS,
      );

      await t.step(
        "Cancel ends the update and tells that server to restart",
        async () => {
          const updates = await changeRollout(t, Endpoints.updatesRolloutCancel);
          t.check("no update is in progress", (updates.rollout ?? null) === null, updates.rollout);
          await awaitConsole(t, early, ServerUpdateMessages.cancelled, since);
          await awaitReports(t, [t.coreServer, late], { status: ServerUpdateStatuses.current, version: releaseVersion("base") });
        },
        STEP_OPTIONS,
      );

      await t.step(
        "every restart ends on the old version",
        async () => {
          for (const server of [early, t.coreServer, late]) await restartInto(t, server, "base", "ready");
          await awaitEveryServerOn(t, "base");
          await expectSessionKept(t);
          await expectDataIntact(t, banned);
        },
        STEP_OPTIONS,
      );

      await t.step(
        "Update now starts the same update again",
        async () => {
          const again = await markServers(t);
          await installWithServers(t, lab.mirror, "minor");
          await awaitRestartRequest(t, minecraftServers(t), "minor", again);
        },
        STEP_OPTIONS,
      );
    });
  },
});

export const updateServersRollback = defineScenario({
  name: "update-servers-rollback",
  description: "a new version whose panel does not start returns to the previous file and database with the next restart",
  topologies: ["standalone", "network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const banned = await t.step("a ban is written before the update", async () => seedBan(t));

      await t.step(
        "the new version does not start",
        async () => {
          const marks = await markServers(t);
          await installWithServers(t, lab.mirror, "broken-minor");
          await awaitRestartRequest(t, minecraftServers(t), "broken-minor", marks);
          const since = await restartInto(t, t.coreServer, "broken-minor", "answering");
          await awaitConsole(t, t.coreServer, ServerUpdateMessages.didNotStart, since);
        },
        STEP_OPTIONS,
      );

      const returned = await t.step(
        "the next restart brings the old version and its database back",
        async () => {
          const since = await restartInto(t, t.coreServer, "base", "ready");
          await awaitConsole(t, t.coreServer, ServerUpdateMessages.returned, since);
          expectRolledBackWithRestore(t, await awaitRolledBack(t));
          await expectDataIntact(t, banned);
          return since;
        },
        STEP_OPTIONS,
      );

      await t.step(
        "it is installed again only after another Update now",
        async () => {
          await awaitEveryServerOn(t, "base");
          await expectNoLine(t, t.coreServer, ServerUpdateMessages.ready, returned);
          await installWithServers(t, lab.mirror, "broken-minor");
          await awaitConsole(t, t.coreServer, ServerUpdateMessages.ready, returned);
        },
        STEP_OPTIONS,
      );
    });
  },
});

export const updateServersRollbackJar = defineScenario({
  name: "update-servers-rollback-jar",
  description: "a server jar that does not start on the new version returns by itself and takes the updated server back with it",
  topologies: ["remote"],
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const banned = await t.step("a ban is written before the update", async () => seedBan(t));

      const since = await t.step(
        "the panel tries the new version once the server runs it, and returns",
        async () => {
          const marks = await markServers(t);
          await installWithServers(t, lab.mirror, "broken-minor");
          await awaitRestartRequest(t, [t.coreServer], "broken-minor", marks);
          const restarted = await restartInto(t, t.coreServer, "broken-minor", "answering");
          expectRolledBackWithRestore(t, await awaitRolledBack(t));
          return restarted;
        },
        STEP_OPTIONS,
      );

      await t.step(
        "the server returns with its next restart",
        async () => {
          await awaitConsole(t, t.coreServer, ServerUpdateMessages.cancelled, since);
          await restartInto(t, t.coreServer, "base", "ready");
          await awaitEveryServerOn(t, "base");
          await expectDataIntact(t, banned);
        },
        STEP_OPTIONS,
      );
    });
  },
});

export const updateServersFailedStart = defineScenario({
  name: "update-servers-failed-start",
  description: "a plugin or mod that does not start returns to the previous file, stays there, and is offered again by Try again",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.everywhere,
  outsideTiers: RUNS_BY_HAND,
  unsupportedBy: needsFixtureAndJarBackend,
  async run(t: ScenarioContext) {
    const server = t.coreServer;
    await withUpdateLab(t, panelHostFirst(t), async (lab) => {
      const banned = await t.step("a ban is written before the update", async () => seedBan(t));

      await t.step(
        "the new file does not start",
        async () => {
          const marks = await markServers(t);
          await installOffered(t, lab.mirror, "broken-plugin");
          await awaitRunning(t, "broken-plugin");
          await awaitRestartRequest(t, [server], "broken-plugin", marks);
          const since = await restartInto(t, server, "broken-plugin", "answering");
          await awaitConsole(t, server, ServerUpdateMessages.didNotStart, since);
        },
        STEP_OPTIONS,
      );

      const returned = await t.step(
        "the next restart brings the old file back and the panel shows the failure",
        async () => {
          const since = await restartInto(t, server, "base", "ready");
          await awaitConsole(t, server, ServerUpdateMessages.returned, since);
          await awaitReports(t, [server], {
            status: ServerUpdateStatuses.failed,
            version: releaseVersion("broken-plugin"),
            problem: ServerUpdateProblems.startFailed,
          });
          await expectNoLine(t, server, ServerUpdateMessages.ready, since);
          await expectDataIntact(t, banned);
          return since;
        },
        STEP_OPTIONS,
      );

      await t.step(
        "Try again prepares it once more",
        async () => {
          await changeRollout(t, Endpoints.updatesRolloutRetry);
          await awaitReports(t, [server], { status: ServerUpdateStatuses.restart, version: releaseVersion("broken-plugin") });
          await awaitConsole(t, server, ServerUpdateMessages.ready, returned);
        },
        STEP_OPTIONS,
      );
    });
  },
});
