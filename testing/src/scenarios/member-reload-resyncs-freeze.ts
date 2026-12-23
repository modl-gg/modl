import { ConsoleCommands, ConsolePatterns, PlayerCommands, StaffMessages, ViaVersionProblems } from "../lib/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { measuredMovement, probeMovement, reloadUnsupported } from "./support";

const MEMBER = "survival";
const HELD_WITHIN_BLOCKS = 0.2;

export const memberReloadResyncsFreeze = defineScenario({
  name: "member-reload-resyncs-freeze",
  description: "a player frozen on a Paper server behind the proxy stays frozen after that server reloads, because the network hub resends the proxy's moderation state",
  topologies: ["network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  unsupportedBy: reloadUnsupported,
  async run(t: ScenarioContext) {
    const target = await t.step("a target joins through the proxy", async () => t.bot(t.playerName("Frz")));

    const onMember = await t.step(`the target moves to ${MEMBER}`, async () => {
      const switches = target.serverSwitches;
      target.chat(PlayerCommands.switchServer(MEMBER));
      await target.awaitServerSwitch(switches);
      return target.serverSwitches;
    });

    await t.step(`the proxy console freezes the target on ${MEMBER}`, async () => {
      const since = target.lastSeq;
      await t.consoleRun(ConsoleCommands.freeze(target.username), { server: t.coreServer, settleMs: 1500, timeoutMs: 10_000 });
      await target.awaitMessage(StaffMessages.frozen, 10_000, since);
      const probe = await probeMovement(target);
      t.evidence("movement while frozen", probe);
      t.check("the target cannot move before the reload", measuredMovement(t, probe, target.username) <= HELD_WITHIN_BLOCKS, probe);
    });

    const reloadedAt = await t.step(`${MEMBER} reloads and rejoins the modl network`, async () => {
      const log = t.env.log(MEMBER);
      const since = await log.mark();
      await t.sendReload(MEMBER);
      await log.waitFor(ConsolePatterns.bukkitReloadComplete, { since, timeoutMs: 120_000, requireRunning: true });
      await log.waitFor(ConsolePatterns.memberBooted, { since, timeoutMs: 240_000, requireRunning: true, failOn: ConsolePatterns.pluginFailed });
      await log.waitFor(ConsolePatterns.memberNetworkConnected, { since, timeoutMs: 60_000, requireRunning: true });
      return since;
    }, { timeoutMs: 420_000 });

    await t.step("the target is still frozen after the reload", async () => {
      const probe = await probeMovement(target);
      t.evidence("movement after the reload", probe);
      if (target.serverSwitches !== onMember) {
        const drop = (await t.env.log(MEMBER).find(ViaVersionProblems.droppedAfterReload(target.username), reloadedAt)).at(0);
        t.require(drop !== undefined, `${target.username} left ${MEMBER} after the reload, so its freeze there could not be measured`);
        t.inconclusive(`${MEMBER} dropped ${target.username} after the reload because the reloaded ViaVersion could not load its classes any more, `
          + `and the proxy moved it to another server: ${drop.text}`);
        return;
      }
      t.check("the target cannot move after the reload (position held within 0.2 blocks)", measuredMovement(t, probe, target.username) <= HELD_WITHIN_BLOCKS, probe);
    }, { timeoutMs: 30_000 });

    await t.step("unfreezing releases the target again", async () => {
      const since = target.lastSeq;
      await t.consoleRun(ConsoleCommands.freeze(target.username), { server: t.coreServer, settleMs: 1500, timeoutMs: 10_000 });
      await target.awaitMessage(StaffMessages.unfrozen, 10_000, since);
      const probe = await probeMovement(target);
      t.evidence("movement after the unfreeze", probe);
      t.check("the target can move again", measuredMovement(t, probe, target.username) > HELD_WITHIN_BLOCKS, probe);
    });
  },
});
