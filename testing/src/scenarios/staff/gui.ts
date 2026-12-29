import { isDeepStrictEqual } from "node:util";
import type { TestBot, WindowSlot, WindowView } from "../../lib/bot/bot";
import { frozeBroadcast, HotbarItems, PlayerCommands, PunishmentActionButtons, StaffMessages } from "../../lib/contract/contract";
import { passOptionalReplayStep } from "../../lib/bot/report-menus";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { sleep } from "../../lib/util";
import { needsMenus } from "../framework/applicability";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { linkedOwnerBot, quitAndAwaitLeft } from "../join-support";
import { memberNames } from "../network-support";
import { awaitHotbarSlot } from "./staff-mode-support";

function summarize(view: WindowView) {
  return {
    title: view.title,
    containerSlots: view.containerSlots,
    items: view.slots.slice(0, 14).map((slot) => ({ slot: slot.slot, name: slot.customName ?? slot.displayName, lore: slot.lore.slice(0, 3) })),
  };
}

function requireSlot(t: ScenarioContext, bot: TestBot, pattern: RegExp): WindowSlot {
  const slot = bot.findSlot(pattern);
  t.require(slot, `no slot matching ${pattern.toString()} in "${bot.readWindow()?.title ?? "no window"}"`);
  return slot;
}

const SHOWN_SESSION_MS = 2000;
const MOVED_ITEM = "dirt";
const FREE_INVENTORY_SLOT = 20;
const INVENTORY_SETTLE_MS = 1500;
const NEXT_PAGE = /^Next Page$/;
const PLAYER_HEAD = /'s Information$/;
const TARGETING_TIMEOUT_MS = 10_000;
const STAFF_MODE_TOGGLED = new RegExp(`${StaffMessages.staffModeEnabled.source}|${StaffMessages.staffModeDisabled.source}`, "i");

async function slotOnAnyPage(t: ScenarioContext, bot: TestBot, pattern: RegExp): Promise<WindowSlot> {
  for (;;) {
    const found = bot.findSlot(pattern);
    const next = bot.findSlot(NEXT_PAGE);
    if (found !== null || next === null) return requireSlot(t, bot, pattern);
    await bot.clickAndAwaitWindow(next.slot);
  }
}

const DURATION_PART = /(\d+)([dhms])/g;
const UNIT_SECONDS: Readonly<Record<string, number>> = { d: 86_400, h: 3600, m: 60, s: 1 };

function durationSeconds(text: string): number | null {
  const parts = [...text.matchAll(DURATION_PART)];
  if (parts.length === 0) return null;
  return parts.reduce((total, [, amount, unit]) => total + Number(amount) * (UNIT_SECONDS[unit ?? ""] ?? 0), 0);
}

function loreDuration(slot: WindowSlot, label: RegExp): number | null {
  const line = slot.lore.find((entry) => label.test(entry));
  return line === undefined ? null : durationSeconds(line.replace(label, ""));
}

async function leaveStaffMode(t: ScenarioContext): Promise<void> {
  const owner = await linkedOwnerBot(t);
  const toggled = (await owner.commandReply(PlayerCommands.staffMode, STAFF_MODE_TOGGLED))
    .map((message) => message.text)
    .findLast((text) => STAFF_MODE_TOGGLED.test(text));
  if (toggled !== undefined && StaffMessages.staffModeEnabled.test(toggled)) {
    await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeDisabled);
  }
}

export const gui = defineScenario({
  name: "gui",
  description: "the standing, report, and punish menus open, render readable items and react to clicks, the staff hotbar freezes a target, and on networks a menu click does not change the player's own inventory",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  unsupportedBy: needsMenus,
  async run(t: ScenarioContext) {
    const player = await t.step("a player joins", async () => t.bot(t.playerName("Gui")));
    const target = await t.step("a target joins", async () => t.bot(t.playerName("GuiT")));
    const targetPlaysSince = Date.now();

    await t.step("the standing menu opens with readable items", async () => {
      const view = await player.openWindow(PlayerCommands.standing);
      t.evidence("standing menu", summarize(view));
      t.check("the menu has items", view.slots.length > 0);
      t.check("items carry names or lore", view.slots.some((slot) => (slot.customName ?? "").length > 0 || slot.lore.length > 0));
      player.closeWindow();
    });

    await t.step("the report menu opens and a category click opens the next menu", async () => {
      const view = await player.openWindow(PlayerCommands.report(target.username));
      t.evidence("report menu", summarize(view));
      const category = requireSlot(t, player, /Cheating/i);
      await player.clickAndAwaitWindow(category.slot);
      await passOptionalReplayStep(player);
      const details = player.readWindow();
      t.evidence("report details menu", details ? summarize(details) : null);
      t.check("the details menu offers to skip details", player.findSlot(/Skip Details/i) !== null);
      player.closeWindow();
    });

    if (memberNames(t).length > 0) {
      await t.step("a menu click leaves the player's own inventory as the server has it", async () => {
        await Promise.all(memberNames(t).map(async (member) => t.env.console(member).rcon(`give ${player.username} ${MOVED_ITEM} 16`)));
        await player.moveItem(MOVED_ITEM, FREE_INVENTORY_SLOT);
        await player.openWindow(PlayerCommands.report(target.username));
        await player.clickAndAwaitWindow(requireSlot(t, player, /Cheating/i).slot);
        player.closeWindow();
        await sleep(INVENTORY_SETTLE_MS);
        const shown = player.belongings().slots;
        await quitAndAwaitLeft(t, player.username);
        const rejoined = await t.bot(player.username);
        await sleep(INVENTORY_SETTLE_MS);
        const stored = rejoined.belongings().slots;
        t.check("the server stored the moved item", stored.some((slot) => slot.slot === FREE_INVENTORY_SLOT && slot.name === MOVED_ITEM), stored);
        t.check("the player saw the same inventory after the click", isDeepStrictEqual(shown, stored), { shown, stored });
      }, { timeoutMs: 90_000 });
    }

    const staffMode = { mayBeOn: false };
    try {
      await t.step("the punish menu opens for the linked owner and responds to a click", async () => {
        const owner = await linkedOwnerBot(t);
        const punishSince = owner.lastSeq;
        const view = await owner.openWindow(PlayerCommands.punish(target.username)).catch((error: unknown) => {
          t.evidence("punish command replies", owner.messagesSince(punishSince).map((message) => message.text));
          throw error;
        });
        t.evidence("punish menu", summarize(view));
        t.check("the punish menu has items", view.slots.length > 0);
        const head = requireSlot(t, owner, PLAYER_HEAD);
        const since = owner.lastSeq;
        staffMode.mayBeOn = true;
        await owner.clickSlot(head.slot);
        const told = await owner.awaitMessage(StaffMessages.targeting, TARGETING_TIMEOUT_MS, since).catch(() => null);
        t.evidence("punish click result", { clicked: head.customName, replies: owner.messagesSince(since).map((message) => message.text) });
        t.check("the click on the player's head targets the player", told?.text.includes(target.username) === true);
        await awaitHotbarSlot(t, owner, HotbarItems.freezeTarget);
        await sleep(INVENTORY_SETTLE_MS);
        if (owner.readWindow()) owner.closeWindow();
      });

      await t.step("the online players menu counts the live session in the total playtime", async () => {
        const owner = await linkedOwnerBot(t);
        await sleep(Math.max(0, targetPlaysSince + SHOWN_SESSION_MS - Date.now()));
        await owner.openWindow(PlayerCommands.staffMenu);
        const tab = requireSlot(t, owner, /^Online Players$/);
        const view = await owner.clickAndAwaitWindow(tab.slot);
        t.evidence("online players menu", summarize(view));
        const entry = await slotOnAnyPage(t, owner, new RegExp(`^${target.username}$`));
        const session = loreDuration(entry, /^Session:\s*/);
        const total = loreDuration(entry, /^Total Playtime:\s*/);
        t.evidence("target playtime lore", { lore: entry.lore, session, total });
        t.check("the session is shown and at least one second", session !== null && session >= 1);
        t.check("the total playtime includes the live session", session !== null && total !== null && total >= session);
        owner.closeWindow();
      });

      await t.step("the staff hotbar freezes the target through the staff action gate", async () => {
        const owner = await linkedOwnerBot(t);
        const targetSince = target.lastSeq;
        const ownerSince = owner.lastSeq;
        await owner.commandReply(PlayerCommands.target(target.username), StaffMessages.targeting, 10_000);
        const freeze = await awaitHotbarSlot(t, owner, HotbarItems.freezeTarget);
        await owner.useHotbarSlot(freeze.slot);
        await target.awaitMessage(StaffMessages.frozen, 10_000, targetSince);
        const broadcast = await owner.awaitMessage(frozeBroadcast(target.username), 10_000, ownerSince).catch(() => null);
        t.evidence("hotbar freeze", { owner: owner.messagesSince(ownerSince).map((message) => message.text) });
        t.check("the freeze from the hotbar is announced to staff", broadcast !== null);

        const releaseSince = target.lastSeq;
        await owner.useHotbarSlot((await awaitHotbarSlot(t, owner, HotbarItems.freezeTarget)).slot);
        await target.awaitMessage(StaffMessages.unfrozen, 10_000, releaseSince);
        await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeDisabled);
        staffMode.mayBeOn = false;
      });
    } finally {
      if (staffMode.mayBeOn) await t.step("the owner's staff mode is turned off again", async () => leaveStaffMode(t));
    }

    await t.step("the Modify button under a punishment issued in game opens the modify menu", async () => {
      const owner = await linkedOwnerBot(t);
      const since = owner.lastSeq;
      owner.chat(PlayerCommands.mute(target.username, "gui action buttons"));
      const buttons = await owner.awaitMessage(PunishmentActionButtons.modifyCommand, 10_000, since);
      const command = PunishmentActionButtons.modifyCommand.exec(buttons.json)?.[1];
      t.require(command, "the punishment action buttons carry no Modify command");
      const clickSince = owner.lastSeq;
      const view = await owner.openWindow(command).catch((error: unknown) => {
        t.evidence("Modify button replies", { command, replies: owner.messagesSince(clickSince).map((message) => message.text) });
        throw error;
      });
      t.evidence("Modify button", { command, menu: summarize(view) });
      t.check("the Modify button opens the modify menu", PunishmentActionButtons.modifyMenuTitle.test(view.title));
      owner.closeWindow();
    });
  },
});
