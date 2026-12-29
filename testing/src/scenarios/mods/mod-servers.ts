import { existsSync, mkdirSync, rmSync } from "node:fs";
import { join } from "node:path";
import { ConsoleCommands, ConsolePatterns, PlayerCommands, RECORD_EVERY_PLAYER } from "../../lib/contract/contract";
import { jsonField } from "../../lib/panel/http";
import { LINES } from "../../lib/server/lines";
import { settings } from "../../lib/settings";
import { SETUP_REPLAY_CHOICE } from "../../lib/panel/setup-choices";
import { MOD_LINE_NAMES } from "../../lib/environment/state";
import type { OneShotStart } from "../../lib/server/mod-servers";
import { modlDir, MOD_MODL_FOLDER } from "../../lib/topology/server-files";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { memberNames } from "../network-support";
import { awaitFeatures } from "../replay/replay-support";

const REPLAY_NOT_AVAILABLE = /Replay recording is not available on this server\./;
export const GUI_UNAVAILABLE = /GUI menus are not available on this server\./;
const REFUSED_STEP_TIMEOUT_MS = 900_000;
const MODL_CONSOLE_TAG = "[modl]";
const OUTPUT_TAIL_LINES = 40;
const LINES_WITHOUT_PACKETEVENTS = LINES.filter((line) => line.paper.packetEventsMissing !== null).map((line) => line.name);

function gameServer(t: ScenarioContext): string {
  return t.topology === "network" ? (memberNames(t)[0] ?? t.coreServer) : t.coreServer;
}

export interface RefusedStart {
  starting: string;
  refusal: string;
  serverDir: string;
  exitsWithError: boolean;
  expectations: readonly (readonly [string, RegExp])[];
  start: () => Promise<OneShotStart>;
}

export async function expectRefusedStart(t: ScenarioContext, refused: RefusedStart): Promise<void> {
  const attempt = await t.step(
    refused.starting,
    async () => {
      rmSync(refused.serverDir, { recursive: true, force: true });
      mkdirSync(refused.serverDir, { recursive: true });
      return refused.start();
    },
    { timeoutMs: REFUSED_STEP_TIMEOUT_MS },
  );
  try {
    await t.step(refused.refusal, () => {
      t.evidence("server output", attempt.output.split("\n").slice(-OUTPUT_TAIL_LINES));
      if (refused.exitsWithError) t.check("the server stops with an error", attempt.exitCode !== 0, { exitCode: attempt.exitCode });
      t.check("the server never finishes starting", !ConsolePatterns.paperReady.test(attempt.output), { exitCode: attempt.exitCode });
      for (const [name, pattern] of refused.expectations) t.expectMatch(name, attempt.output, pattern);
      t.check("modl prints nothing", !attempt.output.includes(MODL_CONSOLE_TAG));
      t.check("modl creates no data folder", !existsSync(join(refused.serverDir, MOD_MODL_FOLDER)));
    });
  } finally {
    rmSync(refused.serverDir, { recursive: true, force: true });
  }
}

export async function expectMenusUnavailable(t: ScenarioContext, server: string, playerPrefix: string): Promise<void> {
  const player = await t.step("a player joins", async () => t.bot(t.playerName(playerPrefix)));
  await t.step("/standing and /report answer that menus are not available", async () => {
    const standing = await player.commandReply(PlayerCommands.standing, GUI_UNAVAILABLE);
    t.expectMatch("/standing names the missing menus", standing.map((message) => message.text).join("\n"), GUI_UNAVAILABLE);
    const report = await player.commandReply(PlayerCommands.report(settings().ownerPlayer), GUI_UNAVAILABLE);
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
        await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, ...SETUP_REPLAY_CHOICE });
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
