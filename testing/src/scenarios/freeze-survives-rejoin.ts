import { ConsoleCommands, StaffMessages } from "../lib/contract";
import { lineOf } from "../lib/lines";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { measuredMovement, memberNames, probeMovement } from "./support";

const HELD_WITHIN_BLOCKS = 0.2;
const DISCONNECT_SETTLE_MS = 2000;
const TELEPORT_DISTANCE_BLOCKS = 1500;
const TELEPORT_SETTLE_MS = 3000;

export const freezeSurvivesRejoin = defineScenario({
  name: "freeze-survives-rejoin",
  description: "a console teleport does not move a frozen player away, a frozen player who disconnects is still frozen when they join again, and the next freeze toggle releases them",
  topologies: ["standalone", "network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const name = t.playerName("FrzR");
    const target = await t.step("a target joins", async () => t.bot(name));

    await t.step("the console freezes the target", async () => {
      const since = target.lastSeq;
      await t.consoleRun(ConsoleCommands.freeze(name), { server: t.coreServer, settleMs: 1500, timeoutMs: 10_000 });
      await target.awaitMessage(StaffMessages.frozen, 10_000, since);
      const probe = await probeMovement(target);
      t.evidence("movement while frozen", probe);
      t.check("the target cannot move while frozen", measuredMovement(t, probe, name) <= HELD_WITHIN_BLOCKS, probe);
    });

    await t.step("a console teleport does not move the frozen target away", async () => {
      const server = memberNames(t)[0] ?? t.coreServer;
      const anchor = target.status().position;
      t.require(anchor !== null, `${name} has no position`);
      const x = (anchor.x + TELEPORT_DISTANCE_BLOCKS).toFixed(1);
      const z = (anchor.z + TELEPORT_DISTANCE_BLOCKS).toFixed(1);
      const reply = await t.env.console(server).rcon(`tp ${name} ${x} ${anchor.y.toFixed(1)} ${z}`);
      t.evidence("teleport reply", reply);
      t.require(lineOf(t.env.state.options).paper.confirmsTeleport(reply), `the server did not run the teleport of ${name}: ${reply}`);
      await t.sleep(TELEPORT_SETTLE_MS);
      const after = target.status().position;
      const drift = after ? Math.hypot(after.x - anchor.x, after.z - anchor.z) : Number.POSITIVE_INFINITY;
      t.evidence("position after the teleport", { server, anchor, after, drift });
      t.check("the frozen target stays where it was frozen", drift <= HELD_WITHIN_BLOCKS, { anchor, after, drift });
    }, { timeoutMs: 30_000 });

    const rejoined = await t.step("the target disconnects and joins again", async () => {
      t.quitBot(name);
      await t.sleep(DISCONNECT_SETTLE_MS);
      return t.bot(name);
    });

    await t.step("the target is still frozen after joining again", async () => {
      await rejoined.awaitMessage(StaffMessages.frozen, 10_000);
      const probe = await probeMovement(rejoined);
      t.evidence("movement after joining again", probe);
      t.check("the target cannot move after joining again", measuredMovement(t, probe, name) <= HELD_WITHIN_BLOCKS, probe);
    }, { timeoutMs: 30_000 });

    await t.step("the next freeze toggle releases the target", async () => {
      const since = rejoined.lastSeq;
      await t.consoleRun(ConsoleCommands.freeze(name), { server: t.coreServer, settleMs: 1500, timeoutMs: 10_000 });
      await rejoined.awaitMessage(StaffMessages.unfrozen, 10_000, since);
      const probe = await probeMovement(rejoined);
      t.evidence("movement after the unfreeze", probe);
      t.check("the target can move again", measuredMovement(t, probe, name) > HELD_WITHIN_BLOCKS, probe);
    });
  },
});
