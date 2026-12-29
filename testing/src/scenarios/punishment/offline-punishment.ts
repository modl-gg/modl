import { ConsoleCommands, punishmentIssued, UNSTARTED_PUNISHMENT_STATUS } from "../../lib/contract/contract";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { chatSettlesTo } from "../chat-probe";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { quitAndAwaitLeft } from "../join-support";
import { punishmentsOf, type PlayerPunishment } from "./punishment-support";

const MUTE_DURATION = "1h";
const MUTE_DURATION_MS = 3_600_000;
const ABSENT_WINDOW_MS = 6000;
const START_TIMEOUT_MS = 10_000;
const POLL_MS = 500;
const CLOCK_TOLERANCE_MS = 2000;

function isUnstarted(punishment: PlayerPunishment): boolean {
  return punishment.data.status === UNSTARTED_PUNISHMENT_STATUS;
}

async function onlyPunishmentOf(t: ScenarioContext, player: string): Promise<PlayerPunishment> {
  const [mute, ...others] = await punishmentsOf(t, player);
  t.require(mute !== undefined && others.length === 0, `${player} does not have exactly one punishment`);
  return mute;
}

async function startedPunishmentOf(t: ScenarioContext, player: string): Promise<PlayerPunishment> {
  const deadline = Date.now() + START_TIMEOUT_MS;
  let mute = await onlyPunishmentOf(t, player);
  while (isUnstarted(mute) && Date.now() < deadline) {
    await t.sleep(POLL_MS);
    mute = await onlyPunishmentOf(t, player);
  }
  return mute;
}

export const offlinePunishment = defineScenario({
  name: "offline-punishment",
  description: "a 1 hour mute given while the player is away does not start until they join, then it runs for the full hour",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.onePerCorePlatform,
  async run(t: ScenarioContext) {
    const name = t.playerName("OffM");
    const observer = await t.step("an observer joins", async () => t.bot(t.playerName("OffO")));

    await t.step("a player joins and leaves", async () => {
      await t.bot(name);
      await quitAndAwaitLeft(t, name);
    });

    await t.step("a mute given while the player is away does not start", async () => {
      await t.consoleExpect(ConsoleCommands.tempMute(name, MUTE_DURATION, "harness offline mute"), punishmentIssued("mute", name));
      const deadline = Date.now() + ABSENT_WINDOW_MS;
      let mute = await onlyPunishmentOf(t, name);
      while (isUnstarted(mute) && Date.now() < deadline) {
        await t.sleep(POLL_MS);
        mute = await onlyPunishmentOf(t, name);
      }
      t.check(`the mute is still unstarted after ${String(ABSENT_WINDOW_MS / 1000)} seconds`, isUnstarted(mute), mute);
    }, { timeoutMs: 60_000 });

    await t.step("the mute starts when the player joins and runs for the full hour", async () => {
      const joinStarted = Date.now();
      const player = await t.bot(name);
      const mute = await startedPunishmentOf(t, name);
      t.check("the mute is in force", mute.data.active && !isUnstarted(mute), mute);
      const startedAt = mute.data.expires === undefined ? null : mute.data.expires - MUTE_DURATION_MS;
      t.check("the hour counts from the join", startedAt !== null && startedAt >= joinStarted - CLOCK_TOLERANCE_MS
        && startedAt <= Date.now() + CLOCK_TOLERANCE_MS, { joinStarted, startedAt });
      t.check("the player's chat is blocked", await chatSettlesTo(t, player, observer, "refused", START_TIMEOUT_MS));
    }, { timeoutMs: 60_000 });
  },
});
