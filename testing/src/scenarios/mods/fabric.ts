import { existsSync, mkdirSync, readdirSync, renameSync } from "node:fs";
import { join } from "node:path";
import { ConsolePatterns } from "../../lib/contract/contract";
import { ensureArtifact, type ArtifactPin } from "../../lib/artifacts";
import { catalogFabricLoader, installFabricServer, startFabricServerOnce } from "../../lib/server/fabric";
import { fabricApiPin } from "../../lib/server/fabric-artifacts";
import { readShippedFabricMod, type ShippedFabricMod } from "./fabric-mod-metadata";
import { MOD_TARGETS } from "../../lib/server/mod-targets";
import { RUNTIME_DIR } from "../../lib/paths";
import { requireModJar } from "../../lib/product";
import { FABRIC_LINE_NAMES } from "../../lib/environment/state";
import { MODS_FOLDER } from "../../lib/topology/server-files";
import { escapeRegExp } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectMenusUnavailable, expectRefusedStart } from "./mod-servers";

const PACKETEVENTS_MOD = /^packetevents-fabric-.*\.jar$/;
const HELD_MODS = "held-mods";
const RESTART_TIMEOUT_MS = 420_000;
const UNSUPPORTED_MINECRAFT = "1.21.5";
const UNSUPPORTED_MINECRAFT_FABRIC_API = "0.128.2+1.21.5";
const REFUSED_START_JAVA = 21;
const REFUSED_START_TIMEOUT_MS = 240_000;
const SUPPORTED_MINECRAFT = newestFabricMinecraftOn(REFUSED_START_JAVA);

function newestFabricMinecraftOn(java: number): string {
  const target = MOD_TARGETS.fabric.findLast((candidate) => candidate.java === java);
  if (target === undefined) throw new Error(`no Fabric target runs on Java ${String(java)}`);
  return target.minecraft;
}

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
  restartsCoreFirst: true,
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
      await t.step("the PacketEvents mod is put back", () => {
        const restored = moveMods(dir, HELD_MODS, MODS_FOLDER, PACKETEVENTS_MOD);
        t.evidence("restored mods", restored);
        t.oweRestart(server);
      });
    }
  },
});

interface FabricRefusedStart {
  minecraft: string;
  serverDir: string;
  fabricApi: ArtifactPin | null;
  reason: string;
  expectations: readonly (readonly [string, RegExp])[];
}

async function expectFabricRefusedStart(t: ScenarioContext, refused: FabricRefusedStart): Promise<void> {
  await expectRefusedStart(t, {
    starting: `a Fabric ${refused.minecraft} server starts with the modl mod${refused.fabricApi === null ? " and no Fabric API" : " and Fabric API"}`,
    refusal: `Fabric Loader refuses the mod ${refused.reason}, and modl never loads`,
    serverDir: refused.serverDir,
    exitsWithError: true,
    expectations: refused.expectations,
    start: async () => {
      const installDir = await installFabricServer(refused.minecraft, catalogFabricLoader(), REFUSED_START_JAVA, t.logger);
      const fabricApi = refused.fabricApi === null ? [] : [await ensureArtifact(refused.fabricApi, t.logger)];
      return startFabricServerOnce(installDir, refused.serverDir, REFUSED_START_JAVA, [...fabricApi, requireModJar("fabric")], REFUSED_START_TIMEOUT_MS);
    },
  });
}

export const fabricUnsupportedMinecraft = defineScenario({
  name: "fabric-unsupported-minecraft",
  description: `the Fabric mod on Minecraft ${UNSUPPORTED_MINECRAFT}, which it has no adapter for, stops the server at mod resolution: Fabric Loader names the supported versions and traces the refusal to the Minecraft adapters, and modl never loads`,
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    const mod = await readShippedFabricMod(requireModJar("fabric"));
    await expectFabricRefusedStart(t, {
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
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    const mod = await readShippedFabricMod(requireModJar("fabric"));
    await expectFabricRefusedStart(t, {
      minecraft: SUPPORTED_MINECRAFT,
      serverDir: join(RUNTIME_DIR, "fabric-without-fabric-api"),
      fabricApi: null,
      reason: "for its missing Fabric API",
      expectations: [["Fabric Loader names the missing fabric-api", missingFabricApi(mod)]],
    });
  },
});
