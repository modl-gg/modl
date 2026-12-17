import { randomInt } from "node:crypto";
import { ConsoleCommands, Endpoints } from "../lib/contract";
import { HttpStatus } from "../lib/http";
import { decodeJoin, encodeDisconnect, encodeLogin } from "../lib/minecraft-api";
import { TOPOLOGY_NAMES } from "../lib/state";
import { offlineUuid } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

const PAGE_FOOTER = /Page (\d+)\/(\d+)/i;
const NO_ALTS = /No linked accounts/i;

function freshPublicAddress(): string {
  return `81.${String(randomInt(1, 255))}.${String(randomInt(1, 255))}.${String(randomInt(1, 255))}`;
}

async function altPages(t: ScenarioContext, player: string): Promise<string[]> {
  const ending = new RegExp(`${PAGE_FOOTER.source}|${NO_ALTS.source}`, "i");
  const first = await t.consoleRun(ConsoleCommands.alts(player, 1), { expect: ending, timeoutMs: 15_000 });
  const total = Number(PAGE_FOOTER.exec(first.matched ?? "")?.[2] ?? 1);
  const lines = [...first.lines];
  for (let page = 2; page <= total; page += 1) {
    lines.push(...(await t.consoleRun(ConsoleCommands.alts(player, page), { expect: PAGE_FOOTER, timeoutMs: 15_000 })).lines);
  }
  return lines;
}

function lists(lines: readonly string[], player: string): boolean {
  return lines.some((line) => line.toLowerCase().includes(player.toLowerCase()));
}

async function joinThroughApi(t: ScenarioContext, player: string, ip: string): Promise<void> {
  const uuid = offlineUuid(player);
  const joined = await t.instance.apiWithCredentials(Endpoints.minecraftJoin, {
    method: "POST",
    auth: "api-key",
    protobuf: encodeLogin({ uuid, name: player, ip }),
  });
  t.check(`the first join of ${player} creates the player`, joined.status === HttpStatus.created, { status: joined.status, body: joined.text });
  if (joined.status !== HttpStatus.created) return;
  const left = await t.instance.apiWithCredentials(Endpoints.minecraftDisconnect, {
    method: "POST",
    auth: "api-key",
    protobuf: encodeDisconnect(uuid, decodeJoin(joined.bytes).sessionStartedAt),
  });
  t.check(`${player} leaves again`, left.status === HttpStatus.ok, { status: left.status, body: left.text });
}

export const alts = defineScenario({
  name: "alts",
  description: "accounts sharing a public address are listed as alts by /alts, accounts sharing a private address are not",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const first = t.playerName("AltA");
    const second = t.playerName("AltB");
    const publicFirst = t.playerName("AltC");
    const publicSecond = t.playerName("AltD");

    await t.step("both accounts join from the same private address", async () => {
      await t.bot(first);
      await t.bot(second);
    });

    await t.step("two other accounts join from the same public address", async () => {
      const address = freshPublicAddress();
      await joinThroughApi(t, publicFirst, address);
      await joinThroughApi(t, publicSecond, address);
    });

    await t.step("console /alts lists the account that shares the public address", async () => {
      const lines = await altPages(t, publicFirst);
      t.check(`${publicSecond} is listed as an alt of ${publicFirst}`, lists(lines, publicSecond), lines);
    });

    await t.step("console /alts does not list the account that shares only the private address", async () => {
      const lines = await altPages(t, first);
      t.check(`${second} is not listed as an alt of ${first}`, !lists(lines, second), lines);
      t.check(`/alts reports no linked accounts for ${first}`, lines.some((line) => NO_ALTS.test(line)), lines);
    });
  },
});
