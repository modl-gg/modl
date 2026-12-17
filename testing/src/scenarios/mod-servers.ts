import { existsSync } from "node:fs";
import { join } from "node:path";
import { ConsoleCommands, PlayerCommands, RECORD_EVERY_PLAYER } from "../lib/contract";
import { jsonField } from "../lib/http";
import { LINES } from "../lib/lines";
import { settings } from "../lib/settings";
import { MOD_LINE_NAMES } from "../lib/state";
import { modlDir } from "../lib/topologies/server-files";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { awaitFeatures, memberNames } from "./support";

const REPLAY_NOT_AVAILABLE = /Replay recording is not available on this server\./;
const GUI_UNAVAILABLE = /GUI menus are not available on this server\./;
const REPLAYS_OFF = { enabled: false } as const;
const LINES_WITHOUT_PACKETEVENTS = LINES.filter((line) => line.paper.packetEventsMissing !== null).map((line) => line.name);

function gameServer(t: ScenarioContext): string {
  return t.topology === "network" ? (memberNames(t)[0] ?? t.coreServer) : t.coreServer;
}

export async function expectMenusUnavailable(t: ScenarioContext, server: string, playerPrefix: string): Promise<void> {
  const player = await t.step("a player joins", async () => t.bot(t.playerName(playerPrefix)));
  await t.step("/standing and /report answer that menus are not available", async () => {
    const standing = await player.runCommand(PlayerCommands.standing, { timeoutMs: 8000 });
    t.expectMatch("/standing names the missing menus", standing.map((message) => message.text).join("\n"), GUI_UNAVAILABLE);
    const report = await player.runCommand(PlayerCommands.report(settings().ownerPlayer), { timeoutMs: 8000 });
    t.expectMatch("/report names the missing menus", report.map((message) => message.text).join("\n"), GUI_UNAVAILABLE);
  });
  await t.step("a console mute still applies", async () => {
    await t.consoleExpect(ConsoleCommands.mute(player.username, "no menus needed"), /muted|issued/i, { server });
  });
}

export const modReplaysUnavailable = defineScenario({
  name: "mod-replays-unavailable",
  description:
    "with replays switched on for every player in the panel, a Fabric, NeoForge, or Forge server reports replays as not supported and inactive with no memory reserved, /replay answers that recording is not available, and no capture folder appears",
  topologies: ["standalone", "network", "remote"],
  coverage: COVERAGE.everywhere,
  lines: MOD_LINE_NAMES,
  async run(t: ScenarioContext) {
    const server = gameServer(t);
    try {
      await t.step("the panel turns replays on for every player", async () => {
        await t.instance.ensureOwnerSession();
        const saved = await t.instance.updateReplaySettings(RECORD_EVERY_PLAYER);
        t.check("replays are switched on", saved.enabled && saved.recordEveryPlayer, saved);
      });
      const player = await t.step("a player joins", async () => t.bot(t.playerName("NoRec")));
      await t.step(`${server} reports replays as not supported`, async () => {
        const features = await awaitFeatures(t, server, (reported) => jsonField(reported, "replaysSupported") === false);
        t.check("replays are not supported", jsonField(features, "replaysSupported") === false, features);
        t.check("no replay is active", jsonField(features, "replaysActive") === false, features);
        t.check("no replay memory is reserved", (jsonField(features, "replayMemoryBudgetMb") ?? 0) === 0, features);
      });
      if (t.topology !== "network") {
        await t.step("/replay record answers that recording is not available", async () => {
          await t.consoleExpect(ConsoleCommands.replayRecord(player.username), REPLAY_NOT_AVAILABLE, { server });
          await t.consoleExpect(ConsoleCommands.replayCapture(player.username), REPLAY_NOT_AVAILABLE, { server });
        });
      }
      await t.step("no capture folder appears", () => {
        const folder = join(modlDir(t.env.server(server).dataDir), "replays");
        t.check(`${folder} does not exist`, !existsSync(folder));
      });
    } finally {
      await t.step("replays are switched off again", async () => {
        await t.instance.updateReplaySettings(REPLAYS_OFF);
      });
    }
  },
});

export const menusUnavailable = defineScenario({
  name: "menus-unavailable",
  description:
    "on a server without PacketEvents (NeoForge and Forge always), modl runs: players join, punishments apply, and menu commands answer that menus are not available on this server instead of opening one",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.everywhere,
  lines: LINES_WITHOUT_PACKETEVENTS,
  async run(t: ScenarioContext) {
    await expectMenusUnavailable(t, t.coreServer, "NoGui");
  },
});
