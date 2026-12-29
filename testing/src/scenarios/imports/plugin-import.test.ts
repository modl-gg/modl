import assert from "node:assert/strict";
import test from "node:test";
import type { TopologyName } from "../../lib/environment/state";
import { historyArrived, loginTimesOf, onTopology, serversChangedBy } from "./plugin-import";
import { ADVANCEDBAN, BANMANAGER, BANSYSTEM, LIBERTYBANS, VANILLA, VANILLA_ON_MODS, type SourcePlugin } from "./plugin-import-sources";

function changedOn(source: SourcePlugin, topology: TopologyName, core: string): string[] {
  const plugin = onTopology(source, topology);
  const holder = plugin.seededOn ?? core;
  return serversChangedBy({ plugin, placement: { core, coreDir: "", holder, holderDir: "" } });
}

await test("only servers whose plugins or modl commands change are restarted", () => {
  assert.deepEqual(changedOn(LIBERTYBANS, "standalone", "paper"), ["paper"]);
  assert.deepEqual(changedOn(ADVANCEDBAN, "network-bungee", "proxy"), ["proxy"]);
  assert.deepEqual(changedOn(VANILLA, "network", "proxy"), ["lobby"]);
  assert.deepEqual(changedOn(VANILLA_ON_MODS, "standalone", "paper"), []);
});

await test("a proxy version answers with its own lines, or with none", () => {
  assert.equal(onTopology(BANMANAGER, "standalone").answers, BANMANAGER.answers);
  assert.equal(onTopology(BANMANAGER, "network").answers, undefined);
  assert.ok(onTopology(LIBERTYBANS, "network").answers?.test("LibertyBans » Banned Steve for Infinite because of Cheating"));
});

await test("the answers are the lines the plugins print", () => {
  const answered: [SourcePlugin, string][] = [
    [ADVANCEDBAN, "AdvancedBan » Steve was successfully muted!"],
    [LIBERTYBANS, "LibertyBans » Unbanned Steve."],
    [BANMANAGER, "Steve has been temporarily muted for 2 hours by Console for Spam"],
    [BANMANAGER, "10.231.12.128 (Steve, Alex) has been permanently banned by Console for Alts"],
    [BANSYSTEM, "BanSystem » Du hast Steve erfolgreich gebannt/gemuted."],
    [BANSYSTEM, "BanSystem » Der Spieler Steve wurde gekickt."],
  ];
  for (const [plugin, line] of answered) assert.match(line, plugin.answers ?? /^$/);
  assert.doesNotMatch("AdvancedBan » Permanently banned", ADVANCEDBAN.answers ?? /^$/);
});

await test("an imported history shows in the login times of a player", () => {
  const own = [loginTimesOf({ ipAddresses: [{ firstLogin: "2026-12-25T15:05:06.700Z", lastLogin: "2026-12-25T15:05:06.700Z" }] })];
  const earlier = [loginTimesOf({ ipAddresses: [{ firstLogin: "2026-12-25T15:05:06.000Z", lastLogin: "2026-12-25T15:05:06.700Z" }] })];
  const later = [loginTimesOf({ ipAddresses: [{ firstLogin: "2026-12-25T15:05:06.700Z", lastLogin: "2026-12-25T15:05:19.000Z" }] })];
  assert.equal(historyArrived("first-login", own, own), false);
  assert.equal(historyArrived("last-login", own, own), false);
  assert.equal(historyArrived("first-login", own, earlier), true);
  assert.equal(historyArrived("last-login", own, earlier), false);
  assert.equal(historyArrived("last-login", own, later), true);
});
