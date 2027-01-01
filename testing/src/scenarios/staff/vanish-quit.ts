import { isDeepStrictEqual } from "node:util";
import type { Belongings, TestBot } from "../../lib/bot/bot";
import { HotbarItems, PlayerCommands, presenceAnnouncement, quitAnnouncement, StaffMessages } from "../../lib/contract/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { escapeRegExp } from "../../lib/util";
import { linkedOwnerBot, quitAndAwaitLeft } from "../join-support";
import { makeOperator, offlineListName, removeOperator } from "../operator-support";
import { awaitHotbarSlot, awaitStaffListVanished, awaitVisibility, staffListShowsVanished } from "./staff-mode-support";

const QUIT_ANNOUNCEMENT_WINDOW_MS = 3000;
const LIST_COMMAND = "/list";
const LIST_REPLY = /players online:/;
const ARMOR = ["iron_helmet", "iron_chestplate"];
const TOOL = "diamond_pickaxe";
const TOOL_SLOT = 40;
const OFF_HAND_ITEM = "shield";
const OFF_HAND_SLOT = 45;
const BLOCKS = "dirt";
const BLOCK_COUNT = 64;
const LEVELS = 7;
const GIVEN_ITEMS = [...ARMOR, TOOL, OFF_HAND_ITEM, BLOCKS];
const BELONGINGS_TIMEOUT_MS = 10_000;
const POLL_MS = 250;
const DEATH_MESSAGE_TIMEOUT_MS = 10_000;

async function belongingsWithin(t: ScenarioContext, bot: TestBot, wanted: (belongings: Belongings) => boolean): Promise<Belongings> {
  const deadline = Date.now() + BELONGINGS_TIMEOUT_MS;
  let belongings = bot.belongings();
  while (!wanted(belongings) && Date.now() < deadline) {
    await t.sleep(POLL_MS);
    belongings = bot.belongings();
  }
  return belongings;
}

function isGiven(slot: Belongings["slots"][number]): boolean {
  return GIVEN_ITEMS.includes(slot.name);
}

function holdsEverythingGiven({ slots, level }: Belongings): boolean {
  const at = (slot: number): string | undefined => slots.find((entry) => entry.slot === slot)?.name;
  return level === LEVELS && at(TOOL_SLOT) === TOOL && at(OFF_HAND_SLOT) === OFF_HAND_ITEM
    && [...ARMOR, BLOCKS].every((name) => slots.some((slot) => slot.name === name));
}

async function equip(t: ScenarioContext, owner: TestBot): Promise<Belongings> {
  const server = t.env.console(t.coreServer);
  const { username } = owner;
  await server.rcon(`clear ${username}`);
  await belongingsWithin(t, owner, ({ slots }) => slots.length === 0);
  await server.rcon(`give ${username} ${BLOCKS} ${String(BLOCK_COUNT)}`);
  for (const item of [TOOL, OFF_HAND_ITEM, ...ARMOR]) await server.rcon(`give ${username} ${item}`);
  await server.rcon(`experience set ${username} ${String(LEVELS)} levels`);
  await owner.moveItem(TOOL, TOOL_SLOT);
  await owner.moveItem(OFF_HAND_ITEM, OFF_HAND_SLOT);
  await owner.wear(ARMOR);
  const belongings = await belongingsWithin(t, owner, holdsEverythingGiven);
  t.require(holdsEverythingGiven(belongings), `${username} does not hold the given items: ${JSON.stringify(belongings)}`);
  return belongings;
}

async function listedPlayers(observer: TestBot): Promise<string> {
  const replies = await observer.commandReply(LIST_COMMAND, LIST_REPLY);
  return replies.map((message) => message.text).filter((text) => text.includes('players online:')).join("\n");
}

function quitAnnouncements(observer: TestBot, player: string, since: number): string[] {
  return observer.messagesSince(since)
    .map((message) => message.text)
    .filter((text) => presenceAnnouncement(player).test(text));
}

async function quitSeenBy(t: ScenarioContext, observer: TestBot, player: string, watch: (since: number) => Promise<unknown>): Promise<string[]> {
  const since = observer.lastSeq;
  await quitAndAwaitLeft(t, player);
  await watch(since);
  return quitAnnouncements(observer, player, since);
}

function deathMessage(player: string): RegExp {
  return new RegExp(`^${escapeRegExp(player)} (?:died|was killed|fell out of the world)`);
}

async function vanishAndQuit(t: ScenarioContext, observerName: string): Promise<void> {
  const observer = await t.step("an observer joins", async () => t.bot(observerName));
  const owner = await t.step("the linked owner joins", async () => linkedOwnerBot(t));

  await t.step("staff mode takes the owner's belongings and gives them back", async () => {
    const before = await equip(t, owner);
    t.evidence("belongings before staff mode", before);
    try {
      await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeEnabled);
      await awaitHotbarSlot(t, owner, HotbarItems.vanish);
      const during = await belongingsWithin(t, owner, ({ slots }) => !slots.some(isGiven));
      t.check("the owner's items are gone in staff mode", !during.slots.some(isGiven), during);
      await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeDisabled);
      const after = await belongingsWithin(t, owner, (belongings) => isDeepStrictEqual(belongings, before));
      t.check("every item, level, and the game mode are back", isDeepStrictEqual(after, before), { before, after });
    } finally {
      await t.env.console(t.coreServer).rcon(`clear ${owner.username}`);
      await t.env.console(t.coreServer).rcon(`experience set ${owner.username} 0 levels`);
    }
  }, { timeoutMs: 120_000 });

  await t.step("the owner turns staff mode on and is vanished", async () => {
    await owner.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeEnabled);
    const vanished = await awaitStaffListVanished(t, owner.username, true);
    t.evidence("vanished in /stafflist", vanished);
    t.require(vanished === true, `${owner.username} is not vanished in staff mode (staff_mode.vanish_on_enable is off)`);
    const listed = await listedPlayers(observer);
    t.check("/list hides the vanished owner from the observer", !listed.includes(owner.username), listed);
  });

  await t.step("the vanished owner dies without a death message", async () => {
    const since = observer.lastSeq;
    await t.env.console(t.coreServer).rcon(`kill ${owner.username}`);
    await t.env.console(t.coreServer).rcon(`kill ${observer.username}`);
    const visibleDeath = await observer.awaitMessage(deathMessage(observer.username), DEATH_MESSAGE_TIMEOUT_MS, since).catch(() => null);
    t.require(visibleDeath !== null, "the later death of the visible observer was never announced, so silence proves nothing");
    const named = observer.messagesSince(since).map((message) => message.text).filter((text) => text.includes(owner.username));
    t.check("no message names the vanished owner", named.length === 0, named);
  });

  await t.step("the vanished owner leaves without a quit announcement", async () => {
    const announcements = await quitSeenBy(t, observer, owner.username, async () => t.sleep(QUIT_ANNOUNCEMENT_WINDOW_MS));
    t.evidence("announcements of the owner seen by the observer", announcements);
    t.check("the observer saw no announcement of the vanished owner", announcements.length === 0, announcements);
  });

  const visibleOwner = await t.step("the owner joins again and is visible", async () => {
    const rejoined = await t.bot(owner.username);
    if ((await staffListShowsVanished(t, rejoined.username)) === true) {
      await rejoined.commandReply(PlayerCommands.staffMode, StaffMessages.staffModeDisabled);
    }
    const vanished = await awaitStaffListVanished(t, rejoined.username, false);
    const seen = await awaitVisibility(observer, rejoined.username, true);
    t.evidence("owner after joining again", { vanished, observerSeesOwner: seen });
    t.require(vanished === false, `${rejoined.username} is still vanished after joining again`);
    t.check("the observer sees the owner", seen);
    const listed = await listedPlayers(observer);
    t.check("/list shows the visible owner to the observer", listed.includes(rejoined.username), listed);
    return rejoined;
  });

  await t.step("the visible owner's next quit is announced", async () => {
    const announcements = await quitSeenBy(t, observer, visibleOwner.username, async (since) =>
      observer.awaitMessage(quitAnnouncement(visibleOwner.username), QUIT_ANNOUNCEMENT_WINDOW_MS, since).catch(() => null));
    t.evidence("announcements of the owner seen by the observer", announcements);
    t.check("the observer saw the owner leave", announcements.some((text) => quitAnnouncement(visibleOwner.username).test(text)), announcements);
  });
}

export const vanishQuit = defineScenario({
  name: "vanish-quit",
  description: "staff mode takes the owner's belongings and gives every one back, a vanished staff member is missing from /list, dies without a death message, and leaves without a quit announcement, and the same staff member is listed and their next quit is announced while visible",
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const observerName = offlineListName(t, "VqObs");
    try {
      await t.step("the observer is made an operator, who may run /list on every platform", async () => makeOperator(t, observerName));
      await vanishAndQuit(t, observerName);
    } finally {
      await removeOperator(t, observerName);
    }
  },
});
