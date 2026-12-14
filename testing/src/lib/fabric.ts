import { existsSync, mkdirSync } from "node:fs";
import { join } from "node:path";
import { ARTIFACTS, artifactPath, ensureArtifact, jarsUnder, type ArtifactId } from "./artifacts";
import type { ServerConsole } from "./console";
import { ConnectedPlatforms } from "./contract";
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
  fabricApi: ArtifactId;
  proxyLite: ArtifactId;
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

function fabricInstallDir(minecraft: string): string {
  return join(BUNDLER_DIR, `fabric-${minecraft}-${fabricLoaderVersion()}`);
}

export async function installFabricServer(minecraft: string, java: number, logger: Logger): Promise<string> {
  await ensureArtifact("fabricInstaller", logger);
  const installDir = fabricInstallDir(minecraft);
  const marker = join(installDir, ".installed");
  if (existsSync(marker)) return installDir;
  mkdirSync(installDir, { recursive: true });
  logger.info(`installing Fabric loader ${fabricLoaderVersion()} for Minecraft ${minecraft} once (downloads the vanilla server from Mojang)`);
  await runOneShot({
    image: temurinJre(java),
    user: hostUser(),
    workdir: "/tmp",
    volumes: [`${ARTIFACT_DIR}:/artifacts:ro`, `${installDir}:/install`],
    environment: { HOME: "/tmp" },
    command: [
      "java", "-jar", `/artifacts/${ARTIFACTS.fabricInstaller.file}`, "server", "-dir", "/install",
      "-mcversion", minecraft, "-loader", fabricLoaderVersion(), "-downloadMinecraft",
    ],
    timeoutMs: 600_000,
  });
  writeText(marker, new Date().toISOString());
  return installDir;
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
      this.target.fabricApi,
      ...(this.target.packetEventsMissing === null ? (["packeteventsFabric"] as const) : []),
      ...(forwarding === "velocity" ? [this.target.proxyLite] : []),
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

function fabricBuild(target: Omit<FabricVersion, "timeOfDay" | "botsJoinThroughVia"> & { era: "1.x" | "26.x" }): FabricBuild {
  const { era, ...version } = target;
  return new FabricBuild({
    ...version,
    timeOfDay: era === "26.x" ? DAY_TIMELINE_QUERY : DAYTIME_QUERY,
    botsJoinThroughVia: era === "26.x",
  });
}

const NO_PACKETEVENTS_BUILD = "PacketEvents has no Fabric build for Minecraft 1.20.1";
const PACKETEVENTS_BEHIND_LOGIN = "PacketEvents 2.15.1 maps Minecraft 26.4 as 26.1 and disconnects every login on the changed 26.4 login packets";
const PACKETEVENTS_CRASHES = "PacketEvents 2.14.0 and 2.15.1 for Fabric stop the server at start on this version (NoSuchMethodError on a method that 1.21.5 added)";

export const FABRIC_BUILDS = {
  "1.20.1": fabricBuild({ minecraft: "1.20.1", java: 17, era: "1.x", fabricApi: "fabricApi1_20_1", proxyLite: "fabricProxyLite1_20_1",
    packetEventsMissing: NO_PACKETEVENTS_BUILD, worldRules: "camel-case" }),
  "1.21.1": fabricBuild({ minecraft: "1.21.1", java: 21, era: "1.x", fabricApi: "fabricApi1_21_1", proxyLite: "fabricProxyLite1_21_1",
    packetEventsMissing: PACKETEVENTS_CRASHES, worldRules: "camel-case" }),
  "1.21.4": fabricBuild({ minecraft: "1.21.4", java: 21, era: "1.x", fabricApi: "fabricApi1_21_4", proxyLite: "fabricProxyLite1_21_1",
    packetEventsMissing: PACKETEVENTS_CRASHES, worldRules: "camel-case" }),
  "1.21.11": fabricBuild({ minecraft: "1.21.11", java: 21, era: "1.x", fabricApi: "fabricApi1_21_11", proxyLite: "fabricProxyLite1_21_11",
    packetEventsMissing: null, worldRules: "snake-case" }),
  "26.2": fabricBuild({ minecraft: "26.2", java: 25, era: "26.x", fabricApi: "fabricApi26_2", proxyLite: "fabricProxyLite26_2",
    packetEventsMissing: null, worldRules: "snake-case" }),
  "26.3": fabricBuild({ minecraft: "26.3", java: 25, era: "26.x", fabricApi: "fabricApi26_3", proxyLite: "fabricProxyLite26_2",
    packetEventsMissing: null, worldRules: "snake-case" }),
  "26.4": fabricBuild({ minecraft: "26.4", java: 25, era: "26.x", fabricApi: "fabricApi26_4", proxyLite: "fabricProxyLite26_4",
    packetEventsMissing: PACKETEVENTS_BEHIND_LOGIN, worldRules: "snake-case" }),
} as const satisfies Record<string, FabricBuild>;
