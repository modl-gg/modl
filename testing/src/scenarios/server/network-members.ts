import { ConsoleCommands, ConsolePatterns, Endpoints, HotbarItems, ImportMessages, PlayerCommands, presenceAnnouncement, ProxyCommandMessages, punishmentIssued, StaffMessages, UNSTARTED_PUNISHMENT_STATUS } from "../../lib/contract/contract";
import { SETUP_REPLAY_CHOICE } from "../../lib/panel/setup-choices";
import { z } from "zod";
import { HttpStatus } from "../../lib/panel/http";
import { isModLine, lineOf } from "../../lib/server/lines";
import type { TestBot } from "../../lib/bot/bot";
import { listServerKeys, ProxiedServerStates } from "../../lib/panel/server-keys";
import { CONTAINER_PORTS } from "../../lib/topology/compose";
import { BEHIND_PROXY_MODE } from "../../lib/topology/modl-config";
import { offlineUuid } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { linkedOwnerBot } from "../join-support";
import { awaitMembersOnHub, awaitProxiedServer, memberNames, proxyLocation } from "../network-support";
import { punishmentsOf, type PlayerPunishment } from "../punishment/punishment-support";
import { captureReplay, recordEveryPlayer } from "../replay/replay-support";
import { awaitHotbarSlot, awaitStaffListVanished, awaitVisibility, staffListShowsVanished } from "../staff/staff-mode-support";

const STAFF_MODE_ENABLED = StaffMessages.staffModeEnabled;
const STAFF_MODE_DISABLED = StaffMessages.staffModeDisabled;
const TARGETING = StaffMessages.targeting;
const FROZEN = StaffMessages.frozen;
const UNFROZEN = StaffMessages.unfrozen;
const FREEZE_DEADLINE_MS = 5000;
const STAT_WIPE_BAN = "5s";
const BAN_KICK_TIMEOUT_MS = 30_000;
const BAN_END_TIMEOUT_MS = 30_000;
const BAN_POLL_MS = 500;
const STAT_WIPE_TIMEOUT_MS = 180_000;
const STAT_WIPE_ACK_TIMEOUT_MS = 60_000;
const ANNOUNCEMENT_SETTLE_MS = 2000;

async function moveTo(t: ScenarioContext, bot: TestBot, server: string): Promise<void> {
  const switches = bot.serverSwitches;
  bot.chat(PlayerCommands.switchServer(server));
  await bot.awaitServerSwitch(switches);
  t.check(`the proxy places ${bot.username} on ${server}`, (await proxyLocation(t, bot.username)) === server);
}

const playerPunishments = z.object({
  profile: z.object({
    punishments: z.array(z.object({ id: z.string(), data: z.object({ statWipeCompleted: z.boolean().optional() }).nullish() })),
  }),
});

async function statWipeCompleted(t: ScenarioContext, player: string, punishmentId: string): Promise<boolean> {
  const result = await t.instance.apiWithCredentials(Endpoints.minecraftPlayer(offlineUuid(player)), { auth: "api-key" });
  if (result.status !== HttpStatus.ok) return false;
  const punishment = playerPunishments.parse(result.json).profile.punishments.find((entry) => entry.id === punishmentId);
  return punishment?.data?.statWipeCompleted === true;
}

async function awaitStatWipeCompleted(t: ScenarioContext, player: string, punishmentId: string): Promise<boolean> {
  const deadline = Date.now() + STAT_WIPE_ACK_TIMEOUT_MS;
  while (Date.now() < deadline) {
    if (await statWipeCompleted(t, player, punishmentId)) return true;
    await t.sleep(2000);
  }
  return false;
}

async function awaitBanRunOut(t: ScenarioContext, player: string, earlier: ReadonlySet<string>): Promise<PlayerPunishment> {
  const deadline = Date.now() + BAN_END_TIMEOUT_MS;
  for (;;) {
    const ban = (await punishmentsOf(t, player)).find((entry) => !earlier.has(entry.id));
    if (ban !== undefined && ban.data.status !== UNSTARTED_PUNISHMENT_STATUS && !ban.data.active) return ban;
    t.require(Date.now() < deadline, `the ban of ${player} did not start and run out within ${String(BAN_END_TIMEOUT_MS)}ms of the kick: ${JSON.stringify(ban ?? null)}`);
    await t.sleep(BAN_POLL_MS);
  }
}

async function freezeLatencyMs(owner: TestBot, target: TestBot, expect: RegExp): Promise<number> {
  const since = target.lastSeq;
  const sentAt = Date.now();
  owner.chat(PlayerCommands.freeze(target.username));
  await target.awaitMessage(expect, 10_000, since);
  return Date.now() - sentAt;
}

export const networkMembers = defineScenario({
  name: "network-members",
  description: "behind-proxy auto-detection, server keys on the network hub, cross-server staff target, hotbar vanish as a staff action, freeze latency, a replay captured on a member and uploaded directly, and a stat wipe run and acknowledged by the members",
  topologies: ["network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const members = memberNames(t);

    await t.step("behind-proxy mode was detected from proxy forwarding on first start", () => {
      const detections = t.env.state.memberDetection;
      t.evidence("detections", detections);
      for (const member of members) {
        t.check(`${member} runs behind the proxy`, detections.find((entry) => entry.server === member)?.writtenMode === BEHIND_PROXY_MODE, detections);
      }
      const firstStarts = detections.filter((entry) => entry.firstStart);
      if (firstStarts.length === 0) t.note("auto-detection was not exercised: the members already had connection.yml (use up --fresh)");
      for (const entry of firstStarts) t.check(`${entry.server} wrote mode: behind-proxy by itself`, entry.autoDetected, entry);
    });

    await t.step("every member is linked to the network hub with its own server key", async () => {
      const linked = await awaitMembersOnHub(t, members);
      t.evidence("members on the hub", linked);
      for (const member of members) {
        t.check(`${member} is listed as a member with its key`, linked.some((entry) => entry.keyName === member && entry.hubConnected), linked);
        const connected = await t.env.log(member).find(ConsolePatterns.memberNetworkConnected);
        t.check(`${member} printed that it joined the modl network`, connected.length > 0, connected.map((line) => line.text));
        t.check(`${member} joined the modl network under its key name`, connected.some((line) => line.text.includes(` as ${member}.`)), connected.map((line) => line.text));
        const mismatch = await t.env.log(member).find(ConsolePatterns.memberServerNameMismatch);
        t.check(`${member} has a server-name that matches its key`, mismatch.length === 0, mismatch.map((line) => line.text));
      }
      const unknownNames = await t.env.log(t.coreServer).find(ConsolePatterns.networkUnknownServerName);
      t.check("every member uses a server name of the proxy config", unknownNames.length === 0, unknownNames.map((line) => line.text));
    });

    await t.step("the panel lists every server of the proxy config with its key as connected", async () => {
      const keys = await listServerKeys(t.instance);
      for (const member of members) {
        const listed = await awaitProxiedServer(t, member, ProxiedServerStates.connected);
        t.evidence(`${member} as listed by the proxy`, listed);
        t.check(`${member} is listed with its own key`, listed.keyId !== null && keys.some((key) => key.id === listed.keyId && key.name === member), listed);
        t.check(`${member} is listed with its address in the proxy config`, listed.address === `${member}:${CONTAINER_PORTS.game}`, listed);
      }
    });

    await t.step("/proxycmd from a member is refused while its key does not allow it", async () => {
      const member = members[0];
      t.require(member, "the network has no member");
      const proxyLog = t.env.log(t.coreServer);
      const since = await proxyLog.mark();
      await t.consoleExpect(ConsoleCommands.proxyImport, ProxyCommandMessages.disabled, { server: member, timeoutMs: 15_000 });
      const printed = await proxyLog.text(since);
      t.check("the proxy ran nothing for the member", !printed.some((line) => ImportMessages.localConsoleOnly.test(line)
        || ImportMessages.previewReady.test(line) || ImportMessages.liteBansMissing.test(line)), printed);
    });

    const owner = await t.step("the linked owner joins through the proxy", async () => linkedOwnerBot(t), { timeoutMs: 180_000 });
    const target = await t.step("a target joins through the proxy", async () => t.bot(t.playerName("Net")));

    await t.step("the target moves to survival", async () => {
      await moveTo(t, target, "survival");
      t.check("the owner is still on lobby", (await proxyLocation(t, owner.username)) === "lobby");
    });

    await t.step("staff mode turns on", async () => {
      await owner.commandReply(PlayerCommands.staffMode, STAFF_MODE_ENABLED);
    });

    const targetSeenBeforeArrival = await t.step("/target follows the target to the other server", async () => {
      const switches = owner.serverSwitches;
      const since = owner.lastSeq;
      const targetSince = target.lastSeq;
      owner.chat(PlayerCommands.target(target.username));
      await owner.awaitServerSwitch(switches, 25_000);
      t.check("the owner is moved to survival", (await proxyLocation(t, owner.username)) === "survival");
      const replies = owner.messagesSince(since).map((message) => message.text);
      t.evidence("target replies", replies);
      t.expectMatch("the target command acknowledged", replies, TARGETING);
      return targetSince;
    });

    await t.step("a vanished owner arrives on survival without a join or advancement announcement", async () => {
      const vanished = await staffListShowsVanished(t, owner.username);
      t.require(vanished !== null, `/stafflist on the proxy does not list ${owner.username}`);
      if (!vanished) {
        t.note("the owner is not vanished (staff_mode.vanish_on_enable is off), so the arrival is announced");
        return;
      }
      await t.sleep(ANNOUNCEMENT_SETTLE_MS);
      const announcements = target.messagesSince(targetSeenBeforeArrival)
        .map((message) => message.text)
        .filter((text) => presenceAnnouncement(owner.username).test(text));
      t.evidence("announcements of the owner seen by the target", announcements);
      t.check("the target saw no announcement of the vanished owner", announcements.length === 0, announcements);
    });

    await t.step("the hotbar vanish toggle on survival travels to the proxy as a staff action", async () => {
      const vanish = await awaitHotbarSlot(t, owner, HotbarItems.vanish);
      const before = await staffListShowsVanished(t, owner.username);
      t.require(before !== null, `/stafflist on the proxy does not list ${owner.username}`);
      const since = owner.lastSeq;
      await owner.useHotbarSlot(vanish.slot);
      await owner.awaitMessage(StaffMessages.vanishToggled, 10_000, since);
      const after = await awaitStaffListVanished(t, owner.username, !before);
      const visibility = await awaitVisibility(target, owner.username, before);
      t.evidence("vanish toggle", { before, after, targetSeesOwner: target.canSee(owner.username) });
      t.check("the proxy's /stafflist reflects the hotbar toggle", after === !before, { before, after });
      t.check("the target's view of the owner follows the toggle", visibility, { vanishedBefore: before });

      const restoreSince = owner.lastSeq;
      await owner.useHotbarSlot((await awaitHotbarSlot(t, owner, HotbarItems.vanish)).slot);
      await owner.awaitMessage(StaffMessages.vanishToggled, 10_000, restoreSince);
      t.check("toggling again restores the previous vanish state", (await awaitStaffListVanished(t, owner.username, before)) === before);
      const refused = await t.env.log(t.coreServer).find(ConsolePatterns.networkRefusedStaffAction);
      t.check("the proxy accepted the hotbar actions from survival", refused.length === 0, refused.map((line) => line.text));
    });

    await t.step("freeze reaches the target on survival within 5 seconds, and unfreeze releases it", async () => {
      const frozenMs = await freezeLatencyMs(owner, target, FROZEN);
      const releasedMs = await freezeLatencyMs(owner, target, UNFROZEN);
      t.evidence("freeze latency", { frozenMs, releasedMs });
      t.check(`the freeze reached the target within ${FREEZE_DEADLINE_MS} ms`, frozenMs <= FREEZE_DEADLINE_MS, frozenMs);
      t.check(`the unfreeze reached the target within ${FREEZE_DEADLINE_MS} ms`, releasedMs <= FREEZE_DEADLINE_MS, releasedMs);
    });

    if (isModLine(lineOf(t.env.state.options))) {
      t.note("no replay capture: the mods have no replay recorder (mod-replays-unavailable covers it)");
    } else {
      await t.step("a replay recorded on survival is captured through the hub and uploaded by survival itself", async () => {
        await recordEveryPlayer(t, "survival");
        try {
          await captureReplay(t, target);
        } finally {
          await t.instance.updateReplaySettings(SETUP_REPLAY_CHOICE);
        }
      }, { timeoutMs: 180_000 });
    }

    await t.step("staff mode turns off", async () => {
      await owner.commandReply(PlayerCommands.staffMode, STAFF_MODE_DISABLED);
    });

    await t.step(
      "a stat wipe after a ban runs on the members and is acknowledged",
      async () => {
        const player = target.username;
        const earlier = new Set((await punishmentsOf(t, player)).map((punishment) => punishment.id));
        const marks = await Promise.all(members.map(async (member) => ({ member, since: await t.env.log(member).mark() })));
        await t.consoleExpect(ConsoleCommands.statWipeBan(player, STAT_WIPE_BAN, "harness stat wipe"), punishmentIssued("ban", player));
        t.evidence("kick by the ban", await target.awaitDisconnect(BAN_KICK_TIMEOUT_MS));
        t.evidence("the ban once it ran out", await awaitBanRunOut(t, player, earlier));
        const relog = await t.bot(player).then(() => null, (error: unknown) => (error instanceof Error ? error.message : String(error)));
        t.evidence("first join after the ban ended", relog ?? "joined");
        t.check("the first join after the ban is refused with the stat-wipe re-log message",
          relog !== null && ConsolePatterns.statWipeRelog.test(relog), relog);
        const executed = await Promise.any(marks.map(async ({ member, since }) => ({
          member,
          line: await t.env.log(member).waitFor(ConsolePatterns.statWipeExecuted, { since, timeoutMs: STAT_WIPE_TIMEOUT_MS }),
        })));
        t.evidence("stat wipe executed", { member: executed.member, line: executed.line.text });
        const execution = ConsolePatterns.statWipeExecuted.exec(executed.line.text);
        t.check("the configured stat-wipe command ran for the player", execution?.[2] === player, executed.line.text);
        const punishmentId = execution?.[3];
        t.require(punishmentId !== undefined, `the stat-wipe line names no punishment: ${executed.line.text}`);
        t.check("the punishment records the completed stat wipe", await awaitStatWipeCompleted(t, player, punishmentId));
        const rejoined = await t.bot(player);
        t.check(`${player} joins again once the stat wipe is acknowledged`, rejoined.connected);
      },
      { timeoutMs: BAN_KICK_TIMEOUT_MS + BAN_END_TIMEOUT_MS + STAT_WIPE_TIMEOUT_MS + STAT_WIPE_ACK_TIMEOUT_MS + 60_000 },
    );
  },
});
