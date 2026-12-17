import { join } from "node:path";
import { z } from "zod";
import { ARTIFACTS, artifactPath, ensureArtifact, jarsUnder, type ArtifactRef } from "./artifacts";
import { VIA_BOT_VERSION } from "./bot-versions";
import { requestSignal } from "./cancellation";
import type { ServerConsole } from "./console";
import { ConnectedPlatforms } from "./contract";
import { catalogFabricApi, fabricProxyLite } from "./fabric-artifacts";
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
import { packetEventsVersion } from "./packetevents-artifacts";
import { catalogVersion, requireFabricModJar } from "./product";
import { hostUser, settings } from "./settings";
import { publishOnce } from "./published-directory";
import { installMods, writeServerProperties } from "./topologies/server-files";
import { writeText } from "./util";

const CONTAINER_INSTALL_DIR = "/server";
const LAUNCH_JAR = "fabric-server-launch.jar";
const MINECRAFT_SERVER_JAR = "server.jar";
const LAUNCHER_PROPERTIES = "fabric-server-launcher.properties";
const PROXY_LITE_CONFIG = join("config", "FabricProxy-Lite.toml");
const LOADER_VERSIONS_URL = "https://meta.fabricmc.net/v2/versions/loader";
const LOADER_VERSION = /^\d+(\.\d+)+$/;

const CAMEL_CASE_WORLD_RULES: readonly string[] = ["gamerule doDaylightCycle false", "gamerule doWeatherCycle false", NOON, "weather clear"];

export type FabricWorldRules = "camel-case" | "snake-case";

export interface FabricVersion {
  minecraft: string;
  loader: string;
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

export function catalogFabricLoader(): string {
  return catalogVersion("fabric-loader");
}

export function requireFabricLoaderVersion(version: string): string {
  if (!LOADER_VERSION.test(version)) throw new Error(`a Fabric Loader version looks like ${catalogFabricLoader()}, got '${version}'`);
  return version;
}

const loaderVersionsSchema = z.array(z.object({ version: z.string(), stable: z.boolean() }));

export async function newestFabricLoader(): Promise<string> {
  const response = await fetch(LOADER_VERSIONS_URL, {
    headers: { "User-Agent": settings().userAgent, Accept: "application/json" },
    signal: requestSignal(30_000),
  });
  if (!response.ok) throw new Error(`${LOADER_VERSIONS_URL} returned ${String(response.status)}`);
  const newest = loaderVersionsSchema.parse(await response.json()).find((loader) => loader.stable);
  if (newest === undefined) throw new Error(`${LOADER_VERSIONS_URL} lists no stable Fabric Loader release`);
  return requireFabricLoaderVersion(newest.version);
}

function fabricInstallDir(minecraft: string, loader: string): string {
  return join(BUNDLER_DIR, `fabric-${minecraft}-${loader}`);
}

export async function installFabricServer(minecraft: string, loader: string, java: number, logger: Logger): Promise<string> {
  await ensureArtifact("fabricInstaller", logger);
  const installDir = fabricInstallDir(minecraft, loader);
  await publishOnce(installDir, async (staging) => {
    logger.info(`installing Fabric loader ${loader} for Minecraft ${minecraft} once (downloads the vanilla server from Mojang)`);
    await runOneShot({
      image: temurinJre(java),
      user: hostUser(),
      workdir: "/tmp",
      volumes: [`${ARTIFACT_DIR}:/artifacts:ro`, `${staging}:/install`],
      environment: { HOME: "/tmp" },
      command: [
        "java", "-jar", `/artifacts/${ARTIFACTS.fabricInstaller.file}`, "server", "-dir", "/install",
        "-mcversion", minecraft, "-loader", loader, "-downloadMinecraft",
      ],
      timeoutMs: 600_000,
    });
  });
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

const FIRST_SNAKE_CASE_RULES = "1.21.11";
const FIRST_DAY_TIMELINE_MAJOR = 26;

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
    return this.target.loader;
  }

  withLoader(loader: string): FabricBuild {
    return new FabricBuild({ ...this.target, loader });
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
    return fabricInstallDir(this.target.minecraft, this.target.loader);
  }

  private modArtifacts(forwarding: ForwardingKind): ArtifactRef[] {
    if (forwarding === "bungeecord") throw new Error("Fabric servers take proxy forwarding only from Velocity (FabricProxy-Lite)");
    return [
      catalogFabricApi(this.target.minecraft),
      ...(this.target.packetEventsMissing === null ? (["packeteventsFabric"] as const) : []),
      ...(forwarding === "velocity" ? [fabricProxyLite(this.target.minecraft)] : []),
      ...(this.target.botsJoinThroughVia ? (["viafabric26", "viabackwardsFabric"] as const) : []),
    ];
  }

  artifacts(forwarding: ForwardingKind): ArtifactRef[] {
    return ["fabricInstaller", ...this.modArtifacts(forwarding)];
  }

  async prepare(logger: Logger): Promise<void> {
    await installFabricServer(this.target.minecraft, this.target.loader, this.target.java, logger);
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
    loader: catalogFabricLoader(),
    java: target.java,
    packetEventsMissing: packetEventsMissing(target, packetEventsVersion()),
    worldRules: compareReleases(target.minecraft, FIRST_SNAKE_CASE_RULES) >= 0 ? "snake-case" : "camel-case",
    timeOfDay: dayTimeline ? DAY_TIMELINE_QUERY : DAYTIME_QUERY,
    botsJoinThroughVia: dayTimeline,
  });
}

export const FABRIC_BUILDS: ReadonlyMap<string, FabricBuild> = new Map(FABRIC_TARGETS.map((target) => [target.minecraft, fabricBuild(target)]));
