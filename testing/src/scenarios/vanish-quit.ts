import type { TestBot } from "../lib/bots/bot";
import { PlayerCommands, presenceAnnouncement, quitAnnouncement, StaffMessages } from "../lib/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { awaitStaffListVanished, awaitVisibility, linkedOwnerBot, staffListShowsVanished } from "./support";

const QUIT_SETTLE_MS = 3000;
const REJOIN_SETTLE_MS = 2500;

function quitAnnouncements(observer: TestBot, player: string, since: number): string[] {
  return observer.messagesSince(since)
    .map((message) => message.text)
    .filter((text) => presenceAnnouncement(player).test(text));
}

async function quitSeenBy(t: ScenarioContext, observer: TestBot, player: string): Promise<string[]> {
  const since = observer.lastSeq;
  t.quitBot(player);
  await t.sleep(QUIT_SETTLE_MS);
  return quitAnnouncements(observer, player, since);
}

export const vanishQuit = defineScenario({
  name: "vanish-quit",
  description: "a vanished staff member leaves without a quit announcement, and the same staff member's next quit while visible is announced",
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const observer = await t.step("an observer joins", async () => t.bot(t.playerName("VqObs")));
    const owner = await t.step("the linked owner joins", async () => linkedOwnerBot(t));

    await t.step("the owner turns staff mode on and is vanished", async () => {
      await owner.runCommand(PlayerCommands.staffMode, { expect: StaffMessages.staffModeEnabled, timeoutMs: 8000 });
      const vanished = await awaitStaffListVanished(t, owner.username, true);
      t.evidence("vanished in /stafflist", vanished);
      t.require(vanished === true, `${owner.username} is not vanished in staff mode (staff_mode.vanish_on_enable is off)`);
    });

    await t.step("the vanished owner leaves without a quit announcement", async () => {
      const announcements = await quitSeenBy(t, observer, owner.username);
      t.evidence("announcements of the owner seen by the observer", announcements);
      t.check("the observer saw no announcement of the vanished owner", announcements.length === 0, announcements);
    });

    const visibleOwner = await t.step("the owner joins again and is visible", async () => {
      await t.sleep(REJOIN_SETTLE_MS);
      const rejoined = await t.bot(owner.username);
      if ((await staffListShowsVanished(t, rejoined.username)) === true) {
        await rejoined.runCommand(PlayerCommands.staffMode, { expect: StaffMessages.staffModeDisabled, timeoutMs: 8000 });
      }
      const vanished = await awaitStaffListVanished(t, rejoined.username, false);
      const seen = await awaitVisibility(observer, rejoined.username, true);
      t.evidence("owner after joining again", { vanished, observerSeesOwner: seen });
      t.require(vanished === false, `${rejoined.username} is still vanished after joining again`);
      t.check("the observer sees the owner", seen);
      return rejoined;
    });

    await t.step("the visible owner's next quit is announced", async () => {
      const announcements = await quitSeenBy(t, observer, visibleOwner.username);
      t.evidence("announcements of the owner seen by the observer", announcements);
      t.check("the observer saw the owner leave", announcements.some((text) => quitAnnouncement(visibleOwner.username).test(text)), announcements);
    });
  },
});
