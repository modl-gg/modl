import { Endpoints } from "../lib/contract";
import { HttpStatus } from "../lib/http";
import { offlineUuid } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { expectJoinRefused, ownerSession } from "./support";

const WHITELIST_CHANGED = /white-?list/i;
const WHITELIST_REFUSAL = /not white-?listed/i;
const JOIN_RECORDED_MS = 10_000;
const POLL_MS = 250;
const MADE_OPERATOR = /Made \S+ a server operator|Opped \S+/i;

async function playerStatus(t: ScenarioContext, name: string): Promise<number> {
  await ownerSession(t);
  return (await t.instance.api(Endpoints.panelPlayer(offlineUuid(name)))).status;
}

async function statusOnceRecorded(t: ScenarioContext, name: string): Promise<number> {
  const deadline = Date.now() + JOIN_RECORDED_MS;
  let status = await playerStatus(t, name);
  while (status === HttpStatus.notFound && Date.now() < deadline) {
    await t.sleep(POLL_MS);
    status = await playerStatus(t, name);
  }
  return status;
}

function offlineListName(t: ScenarioContext, prefix: string): string {
  return t.playerName(prefix).toLowerCase();
}

export const whitelist = defineScenario({
  name: "whitelist",
  description: "the server whitelist refuses an unlisted player before modl stores anything, and listed players and operators join",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const outsider = offlineListName(t, "Unlisted");
    const listed = offlineListName(t, "Listed");
    const operator = offlineListName(t, "Operator");

    await t.consoleExpect("whitelist on", WHITELIST_CHANGED);
    try {
      await t.step("a player missing from the whitelist is refused by the server", async () => {
        const reason = await expectJoinRefused(t, outsider);
        t.evidence("join refused", reason);
        t.expectMatch("the refusal is the server's whitelist message", reason, WHITELIST_REFUSAL);
      });

      await t.step("modl stores nothing for the refused player", async () => {
        const status = await playerStatus(t, outsider);
        t.check("the panel does not know the refused player", status === HttpStatus.notFound, { status });
      });

      await t.step("a whitelisted player joins", async () => {
        await t.consoleExpect(`whitelist add ${listed}`, WHITELIST_CHANGED);
        await t.bot(listed);
        const status = await statusOnceRecorded(t, listed);
        t.check("the panel knows the whitelisted player", status === HttpStatus.ok, { status });
      });

      await t.step("an operator missing from the whitelist joins", async () => {
        await t.consoleExpect(`op ${operator}`, MADE_OPERATOR);
        await t.bot(operator);
      });
    } finally {
      t.quitAllBots();
      await t.consoleRun("whitelist off", { expect: WHITELIST_CHANGED, timeoutMs: 15_000 });
      await t.consoleRun(`deop ${operator}`, { timeoutMs: 5_000 });
    }
  },
});
