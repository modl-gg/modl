import { mkdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { artifactPath, ensureArtifact, jarsUnder, SOFTWARE_NAMES, type ArtifactPin, type ArtifactRef } from "../artifacts";
import type { ServerConsole } from "../console/console";
import { ConnectedPlatforms, type ConnectedPlatform } from "../contract/contract";
import { runOneShot } from "../docker/docker";
import { catalogLoaderVersion, installerPin } from "./forge-artifacts";
import { temurinJre } from "./java-runtime";
import type { Logger } from "../log";
import { modReloadRefusal, VanillaTraits, type OneShotStart } from "./mod-servers";
import { MOD_TARGETS, packetEventsMissing, type ForgeFamilyLoader, type ModTarget } from "./mod-targets";
import { baseJvmOptions, PEACEFUL_FLAT_WORLD, type ForwardingKind, type GameServerBuild, type PaperLaunch, type ServerInstall } from "./paper";
import { packetEventsVersion } from "./packetevents-artifacts";
import { ARTIFACT_DIR } from "../paths";
import { requireModJar } from "../product";
import { publishServerInstall, serverInstallDir } from "./server-installs";
import { hostUser } from "../settings";
import { installMods, writeServerProperties } from "../topology/server-files";
import { writeText } from "../util";

const CONTAINER_INSTALL_DIR = "/server";
const STAGING_MOUNT = "/install";
const ONE_SHOT_DATA_DIR = "/data";
const LIBRARIES = "libraries";
const LAUNCH_ARGUMENTS = "modl-launch-arguments.txt";
const RELATIVE_LIBRARIES = new RegExp(`(^|[\\s:=])${LIBRARIES}(?=/|\\s|$)`, "gm");
const PROXY_COMPATIBLE_FORGE_CONFIG = join("config", "proxy-compatible-forge.toml");
const INSTALL_TIMEOUT_MS = 900_000;

interface LoaderLayout {
  software: string;
  connectedPlatform: ConnectedPlatform;
  installFlag: string;
  argumentsDirectory: (version: string) => string;
}

const LOADER_LAYOUTS: Readonly<Record<ForgeFamilyLoader, LoaderLayout>> = {
  neoforge: {
    software: SOFTWARE_NAMES.neoforge,
    connectedPlatform: ConnectedPlatforms.neoforge,
    installFlag: "--install-server",
    argumentsDirectory: (version) => join(LIBRARIES, "net", "neoforged", "neoforge", version),
  },
  forge: {
    software: SOFTWARE_NAMES.forge,
    connectedPlatform: ConnectedPlatforms.forge,
    installFlag: "--installServer",
    argumentsDirectory: (version) => join(LIBRARIES, "net", "minecraftforge", "forge", version),
  },
};

export function absoluteLibraryPaths(unixArguments: string, installDir: string): string {
  return unixArguments.replace(RELATIVE_LIBRARIES, (_match, separator: string) => `${separator}${installDir}/${LIBRARIES}`);
}

function proxyCompatibleForgeConfig(secret: string): string {
  return ["[forwarding]", "enabled = true", 'mode = "MODERN"', `secret = ${JSON.stringify(secret)}`, "approvedProxyHosts = []", ""].join("\n");
}

export interface ForgeFamilyVersion {
  loader: ForgeFamilyLoader;
  vanilla: VanillaTraits;
  loaderVersion: string;
  installer: ArtifactPin;
  java: number;
  packetEventsMissing: string | null;
}

export class ForgeFamilyBuild implements GameServerBuild {
  readonly regionized = false;
  readonly reloadRefusal: string;
  private readonly target: ForgeFamilyVersion;
  private readonly layout: LoaderLayout;

  constructor(target: ForgeFamilyVersion) {
    this.target = target;
    this.layout = LOADER_LAYOUTS[target.loader];
    this.reloadRefusal = modReloadRefusal(this.layout.software);
  }

  get voicePlatform(): ForgeFamilyLoader {
    return this.target.loader;
  }

  get loader(): ForgeFamilyLoader {
    return this.target.loader;
  }

  get software(): string {
    return this.layout.software;
  }

  get connectedPlatform(): ConnectedPlatform {
    return this.layout.connectedPlatform;
  }

  get packetEventsMissing(): string | null {
    return this.target.packetEventsMissing;
  }

  get version(): string {
    return `${this.target.vanilla.minecraft} (${this.layout.software} ${this.target.loaderVersion})`;
  }

  get buildPin(): string {
    return this.target.loaderVersion;
  }

  get minecraftVersion(): string {
    return this.target.vanilla.minecraft;
  }

  get botVersion(): string {
    return this.target.vanilla.botVersion;
  }

  get botGateway(): string | null {
    return this.target.vanilla.botsNeedVia ? this.target.vanilla.minecraft : null;
  }

  get java(): number {
    return this.target.java;
  }

  vanillaCommand(name: string): string {
    return name;
  }

  private get installer(): ArtifactPin {
    return this.target.installer;
  }

  private get installName(): string {
    return `${this.target.loader}-${this.target.loaderVersion}`;
  }

  private get installDir(): string {
    return serverInstallDir(this.installName);
  }

  private modArtifacts(forwarding: ForwardingKind): ArtifactRef[] {
    if (forwarding === "bungeecord") throw new Error(`${this.layout.software} servers take proxy forwarding only from Velocity (Proxy-Compatible-Forge)`);
    return forwarding === "velocity" ? ["proxyCompatibleForge"] : [];
  }

  artifacts(forwarding: ForwardingKind): ArtifactRef[] {
    return [this.installer, ...this.modArtifacts(forwarding), ...(this.botGateway === null ? [] : (["viaProxy"] as const))];
  }

  async prepare(logger: Logger): Promise<void> {
    const installer = this.installer;
    await ensureArtifact(installer, logger);
    await publishServerInstall(this.installName, async (staging) => {
      logger.info(`installing ${this.layout.software} ${this.target.loaderVersion} for Minecraft ${this.target.vanilla.minecraft} once (downloads the vanilla server from Mojang)`);
      await runOneShot({
        image: temurinJre(this.target.java),
        user: hostUser(),
        workdir: "/tmp",
        volumes: [`${ARTIFACT_DIR}:/artifacts:ro`, `${staging}:${STAGING_MOUNT}`],
        environment: { HOME: "/tmp" },
        command: ["sh", "-c", `cp "/artifacts/${installer.file}" /tmp/installer.jar && exec java -jar /tmp/installer.jar ${this.layout.installFlag} ${STAGING_MOUNT}`],
        timeoutMs: INSTALL_TIMEOUT_MS,
      });
      const unixArguments = readFileSync(join(staging, this.layout.argumentsDirectory(this.target.loaderVersion), "unix_args.txt"), "utf8");
      writeText(join(staging, LAUNCH_ARGUMENTS), absoluteLibraryPaths(unixArguments, CONTAINER_INSTALL_DIR));
    });
  }

  patchedJars(): string[] {
    return jarsUnder(this.installDir);
  }

  launch(heapMb: number): PaperLaunch {
    return { entry: { kind: "argument-file", file: join(this.installDir, LAUNCH_ARGUMENTS) }, jvmOptions: baseJvmOptions(heapMb), serverArgs: "nogui", extraVolumes: [] };
  }

  async install(install: ServerInstall): Promise<void> {
    if (install.realClient) throw new Error(`--real-client is not available on ${this.layout.software} lines`);
    writeServerProperties(install.dir, {
      rconPassword: install.rconPassword,
      forwarding: install.forwarding,
      motd: install.motd,
      world: PEACEFUL_FLAT_WORLD,
    });
    if (install.forwarding.kind === "velocity") writeText(join(install.dir, PROXY_COMPATIBLE_FORGE_CONFIG), proxyCompatibleForgeConfig(install.forwarding.secret));
    const mods = this.modArtifacts(install.forwarding.kind).map(artifactPath);
    await installMods(install.dir, [...mods, ...install.extraJars, install.modlJar]);
  }

  async startOnce(serverDir: string, timeoutMs: number): Promise<OneShotStart> {
    mkdirSync(serverDir, { recursive: true });
    writeText(join(serverDir, "eula.txt"), "eula=true\n");
    await installMods(serverDir, [requireModJar(this.target.loader)]);
    const result = await runOneShot({
      image: temurinJre(this.target.java),
      user: hostUser(),
      workdir: ONE_SHOT_DATA_DIR,
      volumes: [`${this.installDir}:${CONTAINER_INSTALL_DIR}:ro`, `${serverDir}:${ONE_SHOT_DATA_DIR}`],
      environment: { HOME: "/tmp" },
      command: ["java", `@${CONTAINER_INSTALL_DIR}/${LAUNCH_ARGUMENTS}`, "nogui"],
      timeoutMs,
      allowFailure: true,
    });
    return { exitCode: result.code, output: `${result.stdout}${result.stderr}` };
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

function forgeFamilyBuild(loader: ForgeFamilyLoader, target: ModTarget): ForgeFamilyBuild {
  return new ForgeFamilyBuild({
    loader,
    vanilla: new VanillaTraits(target.minecraft),
    loaderVersion: catalogLoaderVersion(loader, target),
    installer: installerPin(loader, catalogLoaderVersion(loader, target)),
    java: target.java,
    packetEventsMissing: packetEventsMissing(target, packetEventsVersion()),
  });
}

export const FORGE_FAMILY_BUILDS: Readonly<Record<ForgeFamilyLoader, ReadonlyMap<string, ForgeFamilyBuild>>> = {
  neoforge: new Map(MOD_TARGETS.neoforge.map((target) => [target.minecraft, forgeFamilyBuild("neoforge", target)])),
  forge: new Map(MOD_TARGETS.forge.map((target) => [target.minecraft, forgeFamilyBuild("forge", target)])),
};
