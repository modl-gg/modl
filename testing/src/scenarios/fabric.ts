import { existsSync, mkdirSync, readdirSync, renameSync, rmSync } from "node:fs";
import { join } from "node:path";
import { ConsoleCommands, ConsolePatterns, PlayerCommands, RECORD_EVERY_PLAYER } from "../lib/contract";
import { ensureArtifact, type ArtifactPin } from "../lib/artifacts";
import { catalogFabricLoader, installFabricServer, startFabricServerOnce } from "../lib/fabric";
import { fabricApiPin } from "../lib/fabric-artifacts";
import { readShippedFabricMod, type ShippedFabricMod } from "../lib/fabric-mod-metadata";
import { jsonField } from "../lib/http";
import { RUNTIME_DIR } from "../lib/paths";
import { requireFabricModJar } from "../lib/product";
import { settings } from "../lib/settings";
import { FABRIC_LINE_NAMES } from "../lib/state";
import { modlDir, MODS_FOLDER } from "../lib/topologies/server-files";
import { escapeRegExp } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { awaitFeatures, memberNames } from "./support";

const REPLAY_NOT_AVAILABLE = /Replay recording is not available on this server\./;
const GUI_UNAVAILABLE = /GUI menus are not available on this server\./;
const PACKETEVENTS_MOD = /^packetevents-fabric-.*\.jar$/;
const HELD_MODS = "held-mods";
const RESTART_TIMEOUT_MS = 420_000;
const REPLAYS_OFF = { enabled: false } as const;
const UNSUPPORTED_MINECRAFT = "1.21.5";
const UNSUPPORTED_MINECRAFT_FABRIC_API = "0.128.2+1.21.5";
const REFUSED_START_LINE = "fabric-1.21.11";
const SUPPORTED_MINECRAFT = REFUSED_START_LINE.slice("fabric-".length);
const REFUSED_START_JAVA = 21;
const REFUSED_START_LINES = [REFUSED_START_LINE] as const;
const REFUSED_START_TIMEOUT_MS = 240_000;
const REFUSED_STEP_TIMEOUT_MS = 900_000;
const MODL_CONSOLE_TAG = "[modl]";
const OUTPUT_TAIL_LINES = 40;

function refusedMod(mod: ShippedFabricMod): string {
  return `Mod '${escapeRegExp(mod.modName)}' \\(${escapeRegExp(mod.modId)}\\) \\S+`;
}

function missingFabricApi(mod: ShippedFabricMod): RegExp {
  return new RegExp(`${refusedMod(mod)} requires any version of [^\\n]*fabric-api[^\\n]*, which is missing!`);
}

function wrongMinecraft(mod: ShippedFabricMod): RegExp {
  return new RegExp(`${refusedMod(mod)} requires version [^\\n]* of 'Minecraft' \\(minecraft\\), but only the wrong version is present: ${escapeRegExp(UNSUPPORTED_MINECRAFT)}!`);
}

function adapterRefusal(mod: ShippedFabricMod): RegExp {
  const adapterIds = mod.adapterIds.map(escapeRegExp).join("|");
  return new RegExp(
    `HARD_DEP ${escapeRegExp(mod.modId)} \\S+ \\{depends ${escapeRegExp(mod.capability)} @|Mod '[^'\\n]+' \\((?:${adapterIds})\\) \\S+ requires version [^\\n]* of 'Minecraft' \\(minecraft\\), but only the wrong version is present: ${escapeRegExp(UNSUPPORTED_MINECRAFT)}!`,
  );
}

function gameServer(t: ScenarioContext): string {
  return t.topology === "network" ? (memberNames(t)[0] ?? t.coreServer) : t.coreServer;
}

function moveMods(serverDir: string, from: string, to: string, pattern: RegExp): string[] {
  const source = join(serverDir, from);
  const target = join(serverDir, to);
  mkdirSync(target, { recursive: true });
  const jars = existsSync(source) ? readdirSync(source).filter((file) => pattern.test(file)) : [];
  for (const jar of jars) renameSync(join(source, jar), join(target, jar));
  return jars;
}

export const fabricReplaysUnavailable = defineScenario({
  name: "fabric-replays-unavailable",
  description:
    "with replays switched on for every player in the panel, a Fabric server reports replays as not supported and inactive with no memory reserved, /replay answers that recording is not available, and no capture folder appears",
  topologies: ["standalone", "network", "remote"],
  coverage: COVERAGE.everywhere,
  lines: FABRIC_LINE_NAMES,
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

export const fabricWithoutPacketEvents = defineScenario({
  name: "fabric-without-packetevents",
  description:
    "a Fabric server without PacketEvents runs modl: players join, punishments apply, and menu commands answer that menus are not available on this server instead of opening one",
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  lines: FABRIC_LINE_NAMES,
  async run(t: ScenarioContext) {
    const server = t.coreServer;
    const dir = t.env.server(server).dataDir;
    let held: string[] = [];
    try {
      await t.step(
        "the server starts without PacketEvents and modl runs",
        async () => {
          t.quitAllBots();
          await t.env.stopGracefully(server);
          held = moveMods(dir, MODS_FOLDER, HELD_MODS, PACKETEVENTS_MOD);
          t.evidence("held mods", held);
          const since = await t.env.log(server).mark();
          await t.env.startExisting(server);
          await t.env.waitForMinecraft(server, since, "core");
          const booted = await t.env.log(server).find(ConsolePatterns.pluginBooted, since);
          t.check("modl is running", booted.length > 0, booted.map((line) => line.text));
        },
        { timeoutMs: RESTART_TIMEOUT_MS },
      );
      const player = await t.step("a player joins", async () => t.bot(t.playerName("NoPE")));
      await t.step("/standing and /report answer that menus are not available", async () => {
        const standing = await player.runCommand(PlayerCommands.standing, { timeoutMs: 8000 });
        t.expectMatch("/standing names the missing menus", standing.map((message) => message.text).join("\n"), GUI_UNAVAILABLE);
        const report = await player.runCommand(PlayerCommands.report(settings().ownerPlayer), { timeoutMs: 8000 });
        t.expectMatch("/report names the missing menus", report.map((message) => message.text).join("\n"), GUI_UNAVAILABLE);
      });
      await t.step("a console mute still applies", async () => {
        await t.consoleExpect(ConsoleCommands.mute(player.username, "no menus needed"), /muted|issued/i, { server });
      });
    } finally {
      await t.step(
        "PacketEvents is reinstalled",
        async () => {
          const restored = moveMods(dir, HELD_MODS, MODS_FOLDER, PACKETEVENTS_MOD);
          t.evidence("restored mods", restored);
          t.evidence("restart", await t.restart(server));
        },
        { timeoutMs: RESTART_TIMEOUT_MS },
      );
    }
  },
});

interface RefusedStart {
  minecraft: string;
  serverDir: string;
  fabricApi: ArtifactPin | null;
  reason: string;
  expectations: readonly (readonly [string, RegExp])[];
}

async function expectRefusedStart(t: ScenarioContext, refused: RefusedStart): Promise<void> {
  const attempt = await t.step(
    `a Fabric ${refused.minecraft} server starts with the modl mod${refused.fabricApi === null ? " and no Fabric API" : " and Fabric API"}`,
    async () => {
      const installDir = await installFabricServer(refused.minecraft, catalogFabricLoader(), REFUSED_START_JAVA, t.logger);
      const fabricApi = refused.fabricApi === null ? [] : [await ensureArtifact(refused.fabricApi, t.logger)];
      rmSync(refused.serverDir, { recursive: true, force: true });
      mkdirSync(refused.serverDir, { recursive: true });
      return startFabricServerOnce(installDir, refused.serverDir, REFUSED_START_JAVA, [...fabricApi, requireFabricModJar()], REFUSED_START_TIMEOUT_MS);
    },
    { timeoutMs: REFUSED_STEP_TIMEOUT_MS },
  );
  try {
    await t.step(`Fabric Loader refuses the mod ${refused.reason}, and modl never loads`, () => {
      t.evidence("server output", attempt.output.split("\n").slice(-OUTPUT_TAIL_LINES));
      t.check("the server stops with an error", attempt.exitCode !== 0, { exitCode: attempt.exitCode });
      for (const [name, pattern] of refused.expectations) t.expectMatch(name, attempt.output, pattern);
      t.check("modl prints nothing", !attempt.output.includes(MODL_CONSOLE_TAG));
      t.check("modl creates no data folder", !existsSync(join(refused.serverDir, "config", "modl")));
    });
  } finally {
    rmSync(refused.serverDir, { recursive: true, force: true });
  }
}

export const fabricUnsupportedMinecraft = defineScenario({
  name: "fabric-unsupported-minecraft",
  description: `the Fabric mod on Minecraft ${UNSUPPORTED_MINECRAFT}, which it has no adapter for, stops the server at mod resolution: Fabric Loader names the supported versions and traces the refusal to the Minecraft adapters, and modl never loads`,
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  lines: REFUSED_START_LINES,
  async run(t: ScenarioContext) {
    const mod = await readShippedFabricMod(requireFabricModJar());
    await expectRefusedStart(t, {
      minecraft: UNSUPPORTED_MINECRAFT,
      serverDir: join(RUNTIME_DIR, "fabric-unsupported-minecraft"),
      fabricApi: fabricApiPin(UNSUPPORTED_MINECRAFT_FABRIC_API),
      reason: "for its Minecraft version and missing adapter",
      expectations: [
        ["Fabric Loader names the supported Minecraft versions", wrongMinecraft(mod)],
        ["Fabric Loader traces the refusal to the Minecraft adapters", adapterRefusal(mod)],
      ],
    });
  },
});

export const fabricWithoutFabricApi = defineScenario({
  name: "fabric-without-fabric-api",
  description: `the Fabric mod on Minecraft ${SUPPORTED_MINECRAFT} without Fabric API stops the server at mod resolution: Fabric Loader names the missing fabric-api, and modl never loads`,
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  lines: REFUSED_START_LINES,
  async run(t: ScenarioContext) {
    const mod = await readShippedFabricMod(requireFabricModJar());
    await expectRefusedStart(t, {
      minecraft: SUPPORTED_MINECRAFT,
      serverDir: join(RUNTIME_DIR, "fabric-without-fabric-api"),
      fabricApi: null,
      reason: "for its missing Fabric API",
      expectations: [["Fabric Loader names the missing fabric-api", missingFabricApi(mod)]],
    });
  },
});
