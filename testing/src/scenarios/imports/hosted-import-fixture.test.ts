import assert from "node:assert/strict";
import test from "node:test";
import { createHostedImportFixture, fillerPlayerCount } from "./hosted-import-fixture";
import { LINES } from "../../lib/server/lines";

await test("mod servers import fewer filler players than Paper", () => {
  const paper = new Set(LINES.filter((line) => line.loader === null).map(fillerPlayerCount));
  const mods = new Set(LINES.filter((line) => line.loader !== null).map(fillerPlayerCount));
  assert.deepEqual([...paper], [120_000]);
  assert.deepEqual([...mods], [40_000]);
});

await test("the expected player count follows the filler players", () => {
  const playersWith = (count: number) => createHostedImportFixture((prefix) => `${prefix}1`, count).seed.expected.players;
  assert.equal(playersWith(5) - playersWith(0), 5);
});
