import { HotbarItems, PlayerCommands, StaffMessages } from "../../lib/contract/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { linkedOwnerBot } from "../join-support";
import { awaitPosition } from "./movement-support";
import { awaitHotbarSlot, awaitVisibility } from "./staff-mode-support";

const TARGET_SELECTOR = /^Target Player$/;
const BESIDE_BLOCKS = 2;
const REPEAT_WINDOW_MS = 2000;
const TARGETING_TIMEOUT_MS = 8000;

export const targetSelector = defineScenario({
  name: "target-selector",
  description: "a staff member in staff mode right-clicks another player with the target selector and is told once that they target them",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.oneTopology,
  async run(t: ScenarioContext) {
    const target = await t.step("a target joins", async () => t.bot(t.playerName("TgtS")));
    const owner = await t.step("the linked owner joins", async () => linkedOwnerBot(t));

    await t.step("the owner stands beside the target in staff mode", async () => {
      await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeEnabled);
      const at = target.status().position;
      t.require(at !== null, `${target.username} has no position`);
      const x = at.x + BESIDE_BLOCKS;
      await t.env.console(t.coreServer).rcon(`tp ${owner.username} ${x.toFixed(1)} ${at.y.toFixed(1)} ${at.z.toFixed(1)}`);
      await awaitPosition(t, owner, x, at.z);
      t.require(await awaitVisibility(owner, target.username, true), `${owner.username} never saw ${target.username}`);
    }, { timeoutMs: 60_000 });

    try {
      await t.step("one right click with the target selector targets the player once", async () => {
        const selector = await awaitHotbarSlot(t, owner, TARGET_SELECTOR);
        const since = owner.lastSeq;
        await owner.rightClickPlayer(target.username, selector.slot);
        await owner.awaitMessage(StaffMessages.targeting, TARGETING_TIMEOUT_MS, since);
        await t.sleep(REPEAT_WINDOW_MS);
        const told = owner.messagesSince(since).map((message) => message.text).filter((text) => StaffMessages.targeting.test(text));
        t.check("the owner is told once", told.length === 1, told);
        t.check("the target hotbar is shown", owner.findHotbarSlot(HotbarItems.freezeTarget) !== null, owner.hotbar().map((slot) => slot.customName));
      });
    } finally {
      await t.step("staff mode turns off", async () => {
        await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeDisabled);
      });
    }
  },
});
