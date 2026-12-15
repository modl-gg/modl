import { existsSync, mkdirSync, mkdtempSync, renameSync, rmSync } from "node:fs";
import { join } from "node:path";
import { ARTIFACT_IDS, ARTIFACTS, artifactPath, ensureArtifact, isArtifactId, jarsUnder, type ArtifactId } from "./artifacts";
import type { ServerConsole } from "./console";
import { ConnectedPlatforms } from "./contract";
import { compareReleases, FABRIC_TARGETS, packetEventsMissing, type FabricTarget } from "./fabric-targets";
import { runOneShot } from "./docker";
import { temurinJre } from "./java-runtime";
import type { Logger } from "./log";
import {
  answersNoon,
  baseJvmOptions,
  DAY_TIMELINE_QUERY,
  DAYTIME_QUERY,
  MODERN_WORLD_RULES,
  NOON,
  PEACEFUL_FLAT_WORLD,
  type ForwardingKind,
  type GameServerBuild,
  type PaperLaunch,
  type ServerInstall,
  type TimeOfDayQuery,
} from "./paper";
import { ARTIFACT_DIR, BUNDLER_DIR } from "./paths";
import { catalogVersion, requireFabricModJar } from "./product";
import { hostUser } from "./settings";
import { installMods, writeServerProperties } from "./topologies/server-files";
import { writeText } from "./util";

const CONTAINER_INSTALL_DIR = "/server";
const LAUNCH_JAR = "fabric-server-launch.jar";
const MINECRAFT_SERVER_JAR = "server.jar";
const LAUNCHER_PROPERTIES = "fabric-server-launcher.properties";
const PROXY_LITE_CONFIG = join("config", "FabricProxy-Lite.toml");
const VIA_BOT_VERSION = "26.1.2";

const CAMEL_CASE_WORLD_RULES: readonly string[] = ["gamerule doDaylightCycle false", "gamerule doWeatherCycle false", NOON, "weather clear"];

export type FabricWorldRules = "camel-case" | "snake-case";

export interface FabricVersion {
  minecraft: string;
  java: number;
  packetEventsMissing: string | null;
  worldRules: FabricWorldRules;
  timeOfDay: TimeOfDayQuery;
  botsJoinThroughVia: boolean;
}

function proxyLiteConfig(secret: string): string {
  return [
    "hackOnlineMode = true",
    "hackEarlySend = false",
    "hackMessageChain = true",
    `disconnectMessage = ${JSON.stringify("This server requires you to connect through the proxy.")}`,
    `secret = ${JSON.stringify(secret)}`,
    "",
  ].join("\n");
}

function fabricLoaderVersion(): string {
  return catalogVersion("fabric-loader");
}

const INSTALLED_MARKER = ".installed";

function fabricInstallDir(minecraft: string): string {
  return join(BUNDLER_DIR, `fabric-${minecraft}-${fabricLoaderVersion()}`);
}

export async function installFabricServer(minecraft: string, java: number, logger: Logger): Promise<string> {
  await ensureArtifact("fabricInstaller", logger);
  const installDir = fabricInstallDir(minecraft);
  if (existsSync(join(installDir, INSTALLED_MARKER))) return installDir;
  logger.info(`installing Fabric loader ${fabricLoaderVersion()} for Minecraft ${minecraft} once (downloads the vanilla server from Mojang)`);
  mkdirSync(BUNDLER_DIR, { recursive: true });
  const stagingDir = mkdtempSync(`${installDir}.partial-`);
  try {
    await runOneShot({
      image: temurinJre(java),
      user: hostUser(),
      workdir: "/tmp",
      volumes: [`${ARTIFACT_DIR}:/artifacts:ro`, `${stagingDir}:/install`],
      environment: { HOME: "/tmp" },
      command: [
        "java", "-jar", `/artifacts/${ARTIFACTS.fabricInstaller.file}`, "server", "-dir", "/install",
        "-mcversion", minecraft, "-loader", fabricLoaderVersion(), "-downloadMinecraft",
      ],
      timeoutMs: 600_000,
    });
    writeText(join(stagingDir, INSTALLED_MARKER), new Date().toISOString());
    publishInstall(stagingDir, installDir);
  } finally {
    rmSync(stagingDir, { recursive: true, force: true });
  }
  return installDir;
}

function publishInstall(stagingDir: string, installDir: string): void {
  if (existsSync(join(installDir, INSTALLED_MARKER))) return;
  rmSync(installDir, { recursive: true, force: true });
  try {
    renameSync(stagingDir, installDir);
  } catch (error) {
    if (!existsSync(join(installDir, INSTALLED_MARKER))) throw error;
  }
}

export interface FabricStartAttempt {
  exitCode: number;
  output: string;
}

export async function startFabricServerOnce(
  installDir: string,
  serverDir: string,
  java: number,
  mods: readonly string[],
  timeoutMs: number,
): Promise<FabricStartAttempt> {
  writeText(join(serverDir, LAUNCHER_PROPERTIES), `serverJar=/install/${MINECRAFT_SERVER_JAR}\n`);
  await installMods(serverDir, mods);
  const result = await runOneShot({
    image: temurinJre(java),
    user: hostUser(),
    workdir: CONTAINER_INSTALL_DIR,
    volumes: [`${installDir}:/install:ro`, `${serverDir}:${CONTAINER_INSTALL_DIR}`],
    environment: { HOME: "/tmp" },
    command: ["java", "-jar", `/install/${LAUNCH_JAR}`, "nogui"],
    timeoutMs,
    allowFailure: true,
  });
  return { exitCode: result.code, output: `${result.stdout}${result.stderr}` };
}

const FIRST_SNAKE_CASE_RULES = "1.21.11";
const FIRST_DAY_TIMELINE_MAJOR = 26;
const FABRIC_API_PREFIX = "fabricApi";
const PROXY_LITE_PREFIX = "fabricProxyLite";

function artifactSuffix(minecraft: string): string {
  return minecraft.replaceAll(".", "_");
}

function fabricApiFor(minecraft: string): ArtifactId {
  const id = `${FABRIC_API_PREFIX}${artifactSuffix(minecraft)}`;
  if (!isArtifactId(id)) throw new Error(`no Fabric API pin ${id} for Minecraft ${minecraft} in fabric-artifacts.ts`);
  const expected = catalogVersion(`fabric-api-${minecraft.replaceAll(".", "-")}`);
  if (ARTIFACTS[id].version !== expected) {
    throw new Error(`the Fabric API pin ${id} is ${ARTIFACTS[id].version}, but the build compiles Minecraft ${minecraft} against ${expected}`);
  }
  return id;
}

function proxyLiteFor(minecraft: string): ArtifactId {
  const candidates = ARTIFACT_IDS.filter((id) => id.startsWith(PROXY_LITE_PREFIX))
    .map((id) => ({ id, from: id.slice(PROXY_LITE_PREFIX.length).replaceAll("_", ".") }))
    .filter((candidate) => compareReleases(candidate.from, minecraft) <= 0)
    .sort((left, right) => compareReleases(right.from, left.from));
  const newest = candidates[0];
  if (newest === undefined) throw new Error(`no FabricProxy-Lite pin in fabric-artifacts.ts supports Minecraft ${minecraft}`);
  return newest.id;
}

export class FabricBuild implements GameServerBuild {
  readonly software = "Fabric";
  readonly connectedPlatform = ConnectedPlatforms.fabric;
  readonly regionized = false;
  readonly reloadRefusal = "Fabric has no plugin reload (/reload reloads only data packs), so modl only restarts with the server";
  private readonly target: FabricVersion;

  constructor(target: FabricVersion) {
    this.target = target;
  }

  vanillaCommand(name: string): string {
    return name;
  }

  get loaderVersion(): string {
    return fabricLoaderVersion();
  }

  get version(): string {
    return `${this.target.minecraft} (loader ${this.loaderVersion})`;
  }

  get minecraftVersion(): string {
    return this.target.minecraft;
  }

  get botVersion(): string {
    return this.target.botsJoinThroughVia ? VIA_BOT_VERSION : this.target.minecraft;
  }

  get java(): number {
    return this.target.java;
  }

  get packetEventsMissing(): string | null {
    return this.target.packetEventsMissing;
  }

  private get installDir(): string {
    return fabricInstallDir(this.target.minecraft);
  }

  private modArtifacts(forwarding: ForwardingKind): ArtifactId[] {
    if (forwarding === "bungeecord") throw new Error("Fabric servers take proxy forwarding only from Velocity (FabricProxy-Lite)");
    return [
      fabricApiFor(this.target.minecraft),
      ...(this.target.packetEventsMissing === null ? (["packeteventsFabric"] as const) : []),
      ...(forwarding === "velocity" ? [proxyLiteFor(this.target.minecraft)] : []),
      ...(this.target.botsJoinThroughVia ? (["viafabric26", "viabackwardsFabric"] as const) : []),
    ];
  }

  artifacts(forwarding: ForwardingKind): ArtifactId[] {
    return ["fabricInstaller", ...this.modArtifacts(forwarding)];
  }

  async prepare(logger: Logger): Promise<void> {
    await installFabricServer(this.target.minecraft, this.target.java, logger);
  }

  patchedJars(): string[] {
    return jarsUnder(this.installDir);
  }

  launch(heapMb: number): PaperLaunch {
    return { jar: join(this.installDir, LAUNCH_JAR), jvmOptions: baseJvmOptions(heapMb), serverArgs: "nogui", extraVolumes: [] };
  }

  async install(install: ServerInstall): Promise<void> {
    if (install.realClient) throw new Error("--real-client is not available on Fabric lines");
    writeServerProperties(install.dir, {
      rconPassword: install.rconPassword,
      forwarding: install.forwarding,
      motd: install.motd,
      world: PEACEFUL_FLAT_WORLD,
    });
    writeText(join(install.dir, LAUNCHER_PROPERTIES), `serverJar=${CONTAINER_INSTALL_DIR}/${MINECRAFT_SERVER_JAR}\n`);
    if (install.forwarding.kind === "velocity") writeText(join(install.dir, PROXY_LITE_CONFIG), proxyLiteConfig(install.forwarding.secret));
    const mods = this.modArtifacts(install.forwarding.kind).map(artifactPath);
    await installMods(install.dir, [...mods, requireFabricModJar()]);
  }

  worldRules(): readonly string[] {
    return this.target.worldRules === "camel-case" ? CAMEL_CASE_WORLD_RULES : MODERN_WORLD_RULES;
  }

  async readTimeOfDay(serverConsole: ServerConsole): Promise<string> {
    return serverConsole.rcon(this.target.timeOfDay.command);
  }

  answersNoon(timeOfDay: string): boolean {
    return answersNoon(timeOfDay);
  }
}

function fabricBuild(target: FabricTarget): FabricBuild {
  const dayTimeline = Number(target.minecraft.split(".")[0]) >= FIRST_DAY_TIMELINE_MAJOR;
  return new FabricBuild({
    minecraft: target.minecraft,
    java: target.java,
    packetEventsMissing: packetEventsMissing(target),
    worldRules: compareReleases(target.minecraft, FIRST_SNAKE_CASE_RULES) >= 0 ? "snake-case" : "camel-case",
    timeOfDay: dayTimeline ? DAY_TIMELINE_QUERY : DAYTIME_QUERY,
    botsJoinThroughVia: dayTimeline,
  });
}

export const FABRIC_BUILDS: ReadonlyMap<string, FabricBuild> = new Map(FABRIC_TARGETS.map((target) => [target.minecraft, fabricBuild(target)]));
