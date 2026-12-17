import { existsSync, mkdirSync, readdirSync, renameSync, rmSync } from "node:fs";
import { join } from "node:path";
import { ConsolePatterns } from "../lib/contract";
import { ensureArtifact, type ArtifactPin } from "../lib/artifacts";
import { catalogFabricLoader, installFabricServer, startFabricServerOnce } from "../lib/fabric";
import { fabricApiPin } from "../lib/fabric-artifacts";
import { readShippedFabricMod, type ShippedFabricMod } from "../lib/fabric-mod-metadata";
import { RUNTIME_DIR } from "../lib/paths";
import { requireModJar } from "../lib/product";
import { FABRIC_LINE_NAMES } from "../lib/state";
import { MODS_FOLDER } from "../lib/topologies/server-files";
import { escapeRegExp } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { expectMenusUnavailable } from "./mod-servers";

const PACKETEVENTS_MOD = /^packetevents-fabric-.*\.jar$/;
const HELD_MODS = "held-mods";
const RESTART_TIMEOUT_MS = 420_000;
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

function moveMods(serverDir: string, from: string, to: string, pattern: RegExp): string[] {
  const source = join(serverDir, from);
  const target = join(serverDir, to);
  mkdirSync(target, { recursive: true });
  const jars = existsSync(source) ? readdirSync(source).filter((file) => pattern.test(file)) : [];
  for (const jar of jars) renameSync(join(source, jar), join(target, jar));
  return jars;
}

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
      await expectMenusUnavailable(t, server, "NoPE");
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
      return startFabricServerOnce(installDir, refused.serverDir, REFUSED_START_JAVA, [...fabricApi, requireModJar("fabric")], REFUSED_START_TIMEOUT_MS);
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
    const mod = await readShippedFabricMod(requireModJar("fabric"));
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
    const mod = await readShippedFabricMod(requireModJar("fabric"));
    await expectRefusedStart(t, {
      minecraft: SUPPORTED_MINECRAFT,
      serverDir: join(RUNTIME_DIR, "fabric-without-fabric-api"),
      fabricApi: null,
      reason: "for its missing Fabric API",
      expectations: [["Fabric Loader names the missing fabric-api", missingFabricApi(mod)]],
    });
  },
});
