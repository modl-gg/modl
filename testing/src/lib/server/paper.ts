import { basename, join } from "node:path";
import { ARTIFACTS, artifactPath, ensureArtifact, jarsUnder, SOFTWARE_NAMES, type ArtifactId, type ArtifactRef, type FillPin, type PaperArtifactId } from "../artifacts";
import { botsNeedVia, botVersionFor } from "./bot-versions";
import { patchYamlFile } from "./config-files";
import { runOneShot } from "../docker/docker";
import type { ServerConsole } from "../console/console";
import { ConnectedPlatforms, ConsolePatterns, type ConnectedPlatform } from "../contract/contract";
import { temurinJre } from "./java-runtime";
import type { Logger } from "../log";
import { ARTIFACT_DIR } from "../paths";
import { publishServerInstall, serverInstallDir } from "./server-installs";
import { hostUser } from "../settings";
import { installPlugins, writePaperFiles, type ProxyForwarding } from "../topology/server-files";
import type { VoicePlatform } from "../voice/hosts";

export type ServerEntry = { kind: "jar"; file: string } | { kind: "argument-file"; file: string };

export function jarEntry(file: string): ServerEntry {
  return { kind: "jar", file };
}

export interface PaperLaunch {
  entry: ServerEntry;
  jvmOptions: string[];
  serverArgs: string;
  extraVolumes: string[];
}

export type WorldProperties = Record<string, string>;

export type ForwardingKind = ProxyForwarding["kind"];

export interface ServerInstall {
  dir: string;
  rconPassword: string;
  forwarding: ProxyForwarding;
  motd: string;
  modlJar: string;
  realClient: boolean;
  extraJars: readonly string[];
}

export interface GameServerBuild {
  readonly software: string;
  readonly connectedPlatform: ConnectedPlatform;
  readonly packetEventsMissing: string | null;
  readonly version: string;
  readonly buildPin: string;
  readonly minecraftVersion: string;
  readonly botVersion: string;
  readonly java: number;
  readonly regionized: boolean;
  readonly reloadRefusal: string | null;
  readonly botGateway: string | null;
  readonly voicePlatform: VoicePlatform;
  vanillaCommand(name: string): string;
  artifacts(forwarding: ForwardingKind, realClient: boolean): ArtifactRef[];
  prepare(logger: Logger): Promise<void>;
  patchedJars(): string[];
  launch(heapMb: number): PaperLaunch;
  install(install: ServerInstall): Promise<void>;
  worldRules(): readonly string[];
  readTimeOfDay(serverConsole: ServerConsole): Promise<string>;
  answersNoon(timeOfDay: string): boolean;
  confirmsTeleport(reply: string): boolean;
}

const FOLIA_RELOAD_REFUSAL = "Folia has no /reload (Bukkit.reload throws UnsupportedOperationException), so modl only restarts with the server";

const VIA_PLUGINS: readonly ArtifactId[] = ["viaversion", "viabackwards"];

const FLAT_WORLD_LAYERS = [
  { block: "minecraft:bedrock", height: 1 },
  { block: "minecraft:dirt", height: 2 },
  { block: "minecraft:grass_block", height: 1 },
];

export const PEACEFUL_FLAT_WORLD: WorldProperties = {
  "level-type": "minecraft\\:flat",
  "generator-settings": JSON.stringify({ biome: "minecraft:plains", layers: FLAT_WORLD_LAYERS }),
  difficulty: "peaceful",
  gamemode: "survival",
};

const LEGACY_PEACEFUL_FLAT_WORLD: WorldProperties = {
  "level-type": "FLAT",
  "generator-settings": "3;minecraft:bedrock,2*minecraft:dirt,minecraft:grass;1;",
  difficulty: "0",
  gamemode: "0",
};

const NOON_TICKS = 6000;

export const NOON = `time set ${String(NOON_TICKS)}`;

const NOON_ANSWER = new RegExp(`\\b${String(NOON_TICKS)}\\b`);

export function confirmsTeleport(reply: string): boolean {
  return ConsolePatterns.teleported.test(reply);
}

export function answersNoon(timeOfDay: string): boolean {
  return NOON_ANSWER.test(timeOfDay);
}

export interface TimeOfDayQuery {
  command: string;
  answer: RegExp;
}

export const DAYTIME_QUERY: TimeOfDayQuery = { command: "time query daytime", answer: /\btime is \d+/i };

export const DAY_TIMELINE_QUERY: TimeOfDayQuery = { command: "time query day", answer: /Timeline minecraft:day is at \d+ tick/ };

export const MODERN_WORLD_RULES: readonly string[] = ["gamerule advance_time false", "gamerule advance_weather false", NOON, "weather clear"];

const LEGACY_LONGEST_CLEAR_WEATHER_SECONDS = 1_000_000;

const LEGACY_WORLD_RULES: readonly string[] = ["gamerule doDaylightCycle false", NOON, `weather clear ${String(LEGACY_LONGEST_CLEAR_WEATHER_SECONDS)}`];

export function baseJvmOptions(heapMb: number): string[] {
  return [`-Xms${String(heapMb)}M`, `-Xmx${String(heapMb)}M`, "-XX:+UseG1GC", "-Djava.awt.headless=true"];
}

export type BungeeCordSettingFile = "spigot.yml" | "paper-global.yml";

export abstract class PaperBuild implements GameServerBuild {
  readonly voicePlatform = "bukkit";
  readonly artifact: PaperArtifactId;
  readonly connectedPlatform = ConnectedPlatforms.spigot;
  readonly packetEventsMissing = null;
  readonly botGateway = null;
  private readonly bungeeCordSetting: BungeeCordSettingFile;

  constructor(artifact: PaperArtifactId, bungeeCordSetting: BungeeCordSettingFile) {
    this.artifact = artifact;
    this.bungeeCordSetting = bungeeCordSetting;
  }

  protected get pin(): FillPin {
    return ARTIFACTS[this.artifact];
  }

  get version(): string {
    return this.pin.version;
  }

  get buildPin(): string {
    return this.pin.version;
  }

  get minecraftVersion(): string {
    return this.pin.source.version;
  }

  get java(): number {
    return this.pin.java;
  }

  get software(): string {
    return SOFTWARE_NAMES[this.pin.source.project];
  }

  get botVersion(): string {
    return botVersionFor(this.minecraftVersion);
  }

  artifacts(_forwarding: ForwardingKind, realClient: boolean): ArtifactRef[] {
    return [this.artifact, ...this.serverPlugins(realClient)];
  }

  async install(install: ServerInstall): Promise<void> {
    writePaperFiles(install.dir, {
      rconPassword: install.rconPassword,
      forwarding: install.forwarding,
      bungeeCordSetting: this.bungeeCordSetting,
      motd: install.motd,
      world: this.worldProperties(),
    });
    const plugins = this.serverPlugins(install.realClient);
    await installPlugins(install.dir, [...plugins.map(artifactPath), ...install.extraJars, install.modlJar]);
    if (plugins.includes("viaversion")) patchYamlFile(join(install.dir, "plugins", "ViaVersion", "config.yml"), { "check-for-updates": false });
  }

  private serverPlugins(realClient: boolean): ArtifactId[] {
    return ["packeteventsSpigot", ...(botsNeedVia(this.minecraftVersion) || realClient ? VIA_PLUGINS : [])];
  }

  get regionized(): boolean {
    return this.pin.source.project === "folia";
  }

  get reloadRefusal(): string | null {
    return this.regionized ? FOLIA_RELOAD_REFUSAL : null;
  }

  vanillaCommand(name: string): string {
    return `minecraft:${name}`;
  }

  protected get patchDir(): string {
    return serverInstallDir(basename(this.pin.file, ".jar"));
  }

  async prepare(logger: Logger): Promise<void> {
    await ensureArtifact(this.artifact, logger);
    await publishServerInstall(basename(this.pin.file, ".jar"), async (staging) => {
      logger.info(`pre-patching ${this.pin.file} once (downloads the vanilla server from Mojang)`);
      await runOneShot({
        image: temurinJre(this.java),
        user: hostUser(),
        workdir: this.patchWorkdir,
        volumes: [`${ARTIFACT_DIR}:/server:ro`, `${staging}:/bundler`],
        environment: { HOME: "/tmp" },
        command: ["java", ...this.patchOptions, "-Dpaperclip.patchonly=true", "-jar", `/server/${this.pin.file}`],
        timeoutMs: 600_000,
      });
    });
  }

  patchedJars(): string[] {
    return jarsUnder(this.patchDir);
  }

  abstract launch(heapMb: number): PaperLaunch;

  protected abstract worldProperties(): WorldProperties;

  abstract worldRules(): readonly string[];

  protected abstract timeOfDayQuery(): TimeOfDayQuery;

  async readTimeOfDay(serverConsole: ServerConsole): Promise<string> {
    const query = this.timeOfDayQuery();
    if (!this.regionized) return serverConsole.rcon(query.command);
    const result = await serverConsole.run(query.command, { expect: query.answer });
    return result.matched ?? result.lines.join("\n");
  }

  answersNoon(timeOfDay: string): boolean {
    return answersNoon(timeOfDay);
  }

  confirmsTeleport(reply: string): boolean {
    return confirmsTeleport(reply);
  }

  protected abstract readonly patchWorkdir: string;

  protected abstract readonly patchOptions: readonly string[];
}

class BundlerPaper extends PaperBuild {
  protected readonly patchWorkdir = "/tmp";
  protected readonly patchOptions: readonly string[] = ["-DbundlerRepoDir=/bundler"];
  private readonly dayQuery: TimeOfDayQuery;

  constructor(artifact: PaperArtifactId, dayQuery: TimeOfDayQuery, bungeeCordSetting: BungeeCordSettingFile) {
    super(artifact, bungeeCordSetting);
    this.dayQuery = dayQuery;
  }

  launch(heapMb: number): PaperLaunch {
    return {
      entry: jarEntry(join(ARTIFACT_DIR, this.pin.file)),
      jvmOptions: [...baseJvmOptions(heapMb), "-Dterminal.jline=false", "-Dterminal.ansi=false", "-DbundlerRepoDir=/bundler"],
      serverArgs: "--nogui",
      extraVolumes: [`${this.patchDir}:/bundler:ro`],
    };
  }

  protected worldProperties(): WorldProperties {
    return PEACEFUL_FLAT_WORLD;
  }

  worldRules(): readonly string[] {
    return MODERN_WORLD_RULES;
  }

  protected timeOfDayQuery(): TimeOfDayQuery {
    return this.dayQuery;
  }
}

class LegacyPaperclipPaper extends PaperBuild {
  protected readonly patchWorkdir = "/bundler";
  protected readonly patchOptions: readonly string[] = [];

  launch(heapMb: number): PaperLaunch {
    return {
      entry: jarEntry(join(this.patchDir, "cache", `patched_${this.minecraftVersion}.jar`)),
      jvmOptions: baseJvmOptions(heapMb),
      serverArgs: "--nojline",
      extraVolumes: [],
    };
  }

  protected worldProperties(): WorldProperties {
    return LEGACY_PEACEFUL_FLAT_WORLD;
  }

  worldRules(): readonly string[] {
    return LEGACY_WORLD_RULES;
  }

  protected timeOfDayQuery(): TimeOfDayQuery {
    return DAYTIME_QUERY;
  }

  override confirmsTeleport(reply: string): boolean {
    return reply.trim() === "" || confirmsTeleport(reply);
  }
}

export const PAPER_BUILDS = {
  paperLatest: new BundlerPaper("paperLatest", DAY_TIMELINE_QUERY, "paper-global.yml"),
  paper121: new BundlerPaper("paper121", DAYTIME_QUERY, "spigot.yml"),
  paperLegacy: new LegacyPaperclipPaper("paperLegacy", "spigot.yml"),
  foliaLatest: new BundlerPaper("foliaLatest", DAY_TIMELINE_QUERY, "spigot.yml"),
} as const satisfies Record<PaperArtifactId, PaperBuild>;
