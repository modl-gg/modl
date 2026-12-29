import { join } from "node:path";
import { z } from "zod";
import { ARTIFACTS, artifactPath, ensureArtifact, jarsUnder, SOFTWARE_NAMES, type ArtifactRef } from "../artifacts";
import { requestSignal } from "../cancellation";
import type { ServerConsole } from "../console/console";
import { ConnectedPlatforms } from "../contract/contract";
import { catalogFabricApi, fabricProxyLite } from "./fabric-artifacts";
import { MOD_TARGETS, packetEventsMissing, type ModTarget } from "./mod-targets";
import { runOneShot } from "../docker/docker";
import { temurinJre } from "./java-runtime";
import type { Logger } from "../log";
import { modReloadRefusal, VanillaTraits, type OneShotStart } from "./mod-servers";
import { baseJvmOptions, jarEntry, PEACEFUL_FLAT_WORLD, type ForwardingKind, type GameServerBuild, type PaperLaunch, type ServerInstall } from "./paper";
import { ARTIFACT_DIR } from "../paths";
import { packetEventsVersion } from "./packetevents-artifacts";
import { catalogVersion } from "../product";
import { hostUser, settings } from "../settings";
import { publishServerInstall, serverInstallDir } from "./server-installs";
import { installMods, writeServerProperties } from "../topology/server-files";
import { writeText } from "../util";

const CONTAINER_INSTALL_DIR = "/server";
const LAUNCH_JAR = "fabric-server-launch.jar";
const MINECRAFT_SERVER_JAR = "server.jar";
const LAUNCHER_PROPERTIES = "fabric-server-launcher.properties";
const PROXY_LITE_CONFIG = join("config", "FabricProxy-Lite.toml");
const LOADER_VERSIONS_URL = "https://meta.fabricmc.net/v2/versions/loader";
const LOADER_VERSION = /^\d+(\.\d+)+$/;

export interface FabricVersion {
  vanilla: VanillaTraits;
  loader: string;
  java: number;
  packetEventsMissing: string | null;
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

function fabricInstallName(minecraft: string, loader: string): string {
  return `fabric-${minecraft}-${loader}`;
}

export async function installFabricServer(minecraft: string, loader: string, java: number, logger: Logger): Promise<string> {
  await ensureArtifact("fabricInstaller", logger);
  return publishServerInstall(fabricInstallName(minecraft, loader), async (staging) => {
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
}

export async function startFabricServerOnce(
  installDir: string,
  serverDir: string,
  java: number,
  mods: readonly string[],
  timeoutMs: number,
): Promise<OneShotStart> {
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
  readonly voicePlatform = "fabric";
  readonly software = SOFTWARE_NAMES.fabric;
  readonly connectedPlatform = ConnectedPlatforms.fabric;
  readonly regionized = false;
  readonly reloadRefusal = modReloadRefusal(SOFTWARE_NAMES.fabric);
  readonly botGateway = null;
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
    return `${this.target.vanilla.minecraft} (loader ${this.loaderVersion})`;
  }

  get buildPin(): string {
    return this.loaderVersion;
  }

  get minecraftVersion(): string {
    return this.target.vanilla.minecraft;
  }

  get botVersion(): string {
    return this.target.vanilla.botVersion;
  }

  get java(): number {
    return this.target.java;
  }

  get packetEventsMissing(): string | null {
    return this.target.packetEventsMissing;
  }

  private get installDir(): string {
    return serverInstallDir(fabricInstallName(this.target.vanilla.minecraft, this.target.loader));
  }

  private modArtifacts(forwarding: ForwardingKind): ArtifactRef[] {
    if (forwarding === "bungeecord") throw new Error("Fabric servers take proxy forwarding only from Velocity (FabricProxy-Lite)");
    return [
      catalogFabricApi(this.target.vanilla.minecraft),
      ...(this.target.packetEventsMissing === null ? (["packeteventsFabric"] as const) : []),
      ...(forwarding === "velocity" ? [fabricProxyLite(this.target.vanilla.minecraft)] : []),
      ...(this.target.vanilla.botsNeedVia ? (["viafabric26", "viabackwardsFabric"] as const) : []),
    ];
  }

  artifacts(forwarding: ForwardingKind): ArtifactRef[] {
    return ["fabricInstaller", ...this.modArtifacts(forwarding)];
  }

  async prepare(logger: Logger): Promise<void> {
    await installFabricServer(this.target.vanilla.minecraft, this.target.loader, this.target.java, logger);
  }

  patchedJars(): string[] {
    return jarsUnder(this.installDir);
  }

  launch(heapMb: number): PaperLaunch {
    return { entry: jarEntry(join(this.installDir, LAUNCH_JAR)), jvmOptions: baseJvmOptions(heapMb), serverArgs: "nogui", extraVolumes: [] };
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
    await installMods(install.dir, [...mods, ...install.extraJars, install.modlJar]);
  }

  worldRules(): readonly string[] {
    return this.target.vanilla.worldRules();
  }

  async readTimeOfDay(serverConsole: ServerConsole): Promise<string> {
    return this.target.vanilla.readTimeOfDay(serverConsole);
  }

  answersNoon(timeOfDay: string): boolean {
    return this.target.vanilla.answersNoon(timeOfDay);
  }

  confirmsTeleport(reply: string): boolean {
    return this.target.vanilla.confirmsTeleport(reply);
  }
}

function fabricBuild(target: ModTarget): FabricBuild {
  return new FabricBuild({
    vanilla: new VanillaTraits(target.minecraft),
    loader: catalogFabricLoader(),
    java: target.java,
    packetEventsMissing: packetEventsMissing(target, packetEventsVersion()),
  });
}

export const FABRIC_BUILDS: ReadonlyMap<string, FabricBuild> = new Map(MOD_TARGETS.fabric.map((target) => [target.minecraft, fabricBuild(target)]));
