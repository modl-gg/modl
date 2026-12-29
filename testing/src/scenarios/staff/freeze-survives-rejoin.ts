import { StaffMessages } from "../../lib/contract/contract";
import { lineOf } from "../../lib/server/lines";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { quitAndAwaitLeft } from "../join-support";
import { distance, HELD_WITHIN_BLOCKS, measuredMovement, probeMovement, probeRelease, toggleFreeze } from "./movement-support";
import { memberNames } from "../network-support";

const TELEPORT_DISTANCE_BLOCKS = 1500;

export const freezeSurvivesRejoin = defineScenario({
  name: "freeze-survives-rejoin",
  description: "a console teleport does not move a frozen player away, a frozen player who disconnects is still frozen when they join again, and the next freeze toggle releases them",
  topologies: ["standalone", "network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const name = t.playerName("FrzR");
    const target = await t.step("a target joins", async () => t.bot(name));

    await t.step("the console freezes the target", async () => toggleFreeze(t, target, StaffMessages.frozen));

    await t.step("neither a console teleport nor walking moves the frozen target away", async () => {
      const server = memberNames(t)[0] ?? t.coreServer;
      const anchor = target.status().position;
      t.require(anchor !== null, `${name} has no position`);
      const x = (anchor.x + TELEPORT_DISTANCE_BLOCKS).toFixed(1);
      const z = (anchor.z + TELEPORT_DISTANCE_BLOCKS).toFixed(1);
      const reply = await t.env.console(server).rcon(`tp ${name} ${x} ${anchor.y.toFixed(1)} ${z}`);
      t.evidence("teleport reply", reply);
      t.require(lineOf(t.env.state.options).paper.confirmsTeleport(reply), `the server did not run the teleport of ${name}: ${reply}`);
      const afterReply = target.status().position;
      const probe = await probeMovement(target);
      const movedWhileWalking = measuredMovement(t, probe, name);
      const drift = probe.to === null ? null : distance(anchor, probe.to);
      const positions = { server, anchor, afterReply, afterWalk: probe.to, movedWhileWalking, drift };
      t.evidence("positions around the teleport and the walk", positions);
      t.check("the frozen target stays where it was frozen", drift !== null && drift <= HELD_WITHIN_BLOCKS, positions);
    }, { timeoutMs: 30_000 });

    const rejoined = await t.step("the target disconnects and joins again", async () => {
      await quitAndAwaitLeft(t, name);
      return t.bot(name);
    });

    await t.step("the target is still frozen after joining again", async () => {
      await rejoined.awaitMessage(StaffMessages.frozen, 10_000);
      const probe = await probeMovement(rejoined);
      t.evidence("movement after joining again", probe);
      t.check("the target cannot move after joining again", measuredMovement(t, probe, name) <= HELD_WITHIN_BLOCKS, probe);
    }, { timeoutMs: 30_000 });

    await t.step("the next freeze toggle releases the target", async () => {
      await toggleFreeze(t, rejoined, StaffMessages.unfrozen);
      const probe = await probeRelease(rejoined);
      t.evidence("movement after the unfreeze", probe);
      t.check("the target can move again", measuredMovement(t, probe, name) > HELD_WITHIN_BLOCKS, probe);
    });
  },
});
