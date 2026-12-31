import { appealCodeIn, ConsoleCommands, Endpoints, PlayerNotices, publicPunishmentNotice, punishmentIssued } from "../../lib/contract/contract";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { apiErrorCode, HttpStatus, jsonField } from "../../lib/panel/http";
import { offlineUuid } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectJoinRefused, freshPublicAddress, loginThroughApi } from "../join-support";
import { ownerSession } from "../session-support";
import { punishmentsOf, setSilentByDefault } from "./punishment-support";

function onlineFlag(body: unknown): boolean | null {
  if (body === null || typeof body !== "object") return null;
  for (const [key, value] of Object.entries(body)) {
    if (key === "isOnline" && typeof value === "boolean") return value;
    const nested = onlineFlag(value);
    if (nested !== null) return nested;
  }
  return null;
}

export const banKick = defineScenario({
  name: "ban-kick",
  description: "a console ban kicks the online player immediately over realtime and denies the rejoin, and the code in the kick message lets the player appeal; with punishments silent by default only a -public ban is announced",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const target = t.playerName("Ban");
    const bot = await t.step("the target joins", async () => t.bot(target));

    await t.step("a console ban kicks the online target in realtime", async () => {
      const disconnected = bot.awaitDisconnect(30_000);
      const started = Date.now();
      await t.consoleExpect(ConsoleCommands.ban(target, "harness e2e ban"), punishmentIssued("ban", target));
      const reason = await disconnected;
      t.evidence("kick", { reason, latencyMs: Date.now() - started });
      t.expectMatch("the kick message is the ban message", reason, PlayerNotices.banned);
    });

    await t.step("the banned player is denied on rejoin", async () => {
      await expectJoinRefused(t, target, PlayerNotices.banned);
    });

    await t.step("the banned player appeals with the code from the kick message", async () => {
      const [ban] = await punishmentsOf(t, target);
      t.require(ban !== undefined, "the ban is not stored");
      const appeal = { punishmentId: ban.id, playerUuid: offlineUuid(target), email: "player@modl.test", additionalData: { why: "This ban was a mistake." } };
      const post = async (path: string, json: object) => t.instance.api(path, { method: "POST", json, auth: "none" });
      const refused = await post(Endpoints.publicAppeals, appeal);
      t.check("an appeal without a code is refused", apiErrorCode(refused) === "APPEAL_CODE_REQUIRED", refused.text);
      const offered = await post(Endpoints.publicAppealCodes, { punishmentId: ban.id });
      t.check("the code is offered for the ban screen", offered.status === HttpStatus.ok && jsonField(offered.json, "shownInChat") !== true, offered.text);
      const code = appealCodeIn(await expectJoinRefused(t, target, PlayerNotices.banned), ban.id);
      t.require(code !== null, "the kick message names no appeal code");
      const created = await post(Endpoints.publicAppeals, { ...appeal, code });
      t.check("the appeal is accepted with the code", created.status === HttpStatus.ok || created.status === HttpStatus.created, created.text);
    });

    await t.step("the panel does not show the refused player as online", async () => {
      await ownerSession(t);
      const result = await t.instance.api(Endpoints.panelPlayer(offlineUuid(target)));
      const online = onlineFlag(result.json);
      t.evidence("player", { status: result.status, isOnline: online });
      t.check("the player is offline after the refused rejoin", result.status === 200 && online === false);
    });

    try {
      await t.step("with punishments silent by default only a -public ban is announced", async () => {
        const observer = await t.bot(t.playerName("BanO"));
        const ordinary = t.playerName("BanS");
        const silentAndPublic = t.playerName("BanB");
        const announced = t.playerName("BanP");
        for (const player of [ordinary, silentAndPublic, announced]) {
          const login = await loginThroughApi(t, player, freshPublicAddress());
          t.require(login.created, `${player} was not created`);
        }
        await setSilentByDefault(t, true);
        const since = observer.lastSeq;
        await t.consoleExpect(ConsoleCommands.ban(ordinary, "harness silent ban"), punishmentIssued("ban", ordinary));
        await t.consoleExpect(ConsoleCommands.silentPublicBan(silentAndPublic, "harness silent ban"), punishmentIssued("ban", silentAndPublic));
        await t.consoleExpect(ConsoleCommands.publicBan(announced, "harness public ban"), punishmentIssued("ban", announced));
        const announcement = await observer.awaitMessage(publicPunishmentNotice(announced, "banned"), 10_000, since).catch(() => null);
        const heard = observer.messagesSince(since).map((message) => message.text);
        t.evidence("observer chat", heard);
        t.check("the -public ban is announced", announcement !== null);
        for (const player of [ordinary, silentAndPublic]) {
          t.check(`the ban of ${player} is stored`, (await punishmentsOf(t, player)).length === 1);
          t.check(`the ban of ${player} is not announced`, !heard.some((text) => publicPunishmentNotice(player, "banned").test(text)), heard);
        }
      }, { timeoutMs: 120_000 });
    } finally {
      await t.step("punishments are announced by default again", async () => setSilentByDefault(t, false));
    }
  },
});
