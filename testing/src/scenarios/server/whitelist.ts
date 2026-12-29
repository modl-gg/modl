import { Endpoints } from "../../lib/contract/contract";
import { HttpStatus } from "../../lib/panel/http";
import { offlineUuid } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectJoinRefused } from "../join-support";
import { makeOperator, offlineListName, removeOperator } from "../operator-support";
import { ownerSession } from "../session-support";

const WHITELIST_CHANGED = /white-?list/i;
const WHITELIST_OFF = /whitelist is (?:now|already) turned off|turned off the whitelist/i;
const WHITELIST_REFUSAL = /not white-?listed/i;
const JOIN_RECORDED_MS = 10_000;
const POLL_MS = 250;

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

export const whitelist = defineScenario({
  name: "whitelist",
  description: "the server whitelist refuses an unlisted player before modl stores anything, and listed players and operators join",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const outsider = offlineListName(t, "Unlisted");
    const listed = offlineListName(t, "Listed");
    const operator = offlineListName(t, "Operator");

    try {
      await t.step("the server whitelist is turned on", async () => {
        await t.consoleExpect("whitelist on", WHITELIST_CHANGED);
      });

      await t.step("a player missing from the whitelist is refused by the server", async () => {
        await expectJoinRefused(t, outsider, WHITELIST_REFUSAL);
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
        await makeOperator(t, operator);
        await t.bot(operator);
      });
    } finally {
      t.quitAllBots();
      try {
        await t.step("the server whitelist is turned off again", async () => {
          await t.consoleExpect("whitelist off", WHITELIST_OFF);
        });
      } finally {
        await removeOperator(t, operator);
      }
    }
  },
});
