import { ARTIFACTS, type VelocityArtifactId } from "../artifacts";
import { requireTestedBotVersion } from "./bot-versions";
import { FABRIC_BUILDS, FabricBuild } from "./fabric";
import { FORGE_FAMILY_BUILDS } from "./forge-servers";
import { MOD_LOADERS, MOD_TARGETS, modLineName, PROXY_FORWARDING_MODS, proxyForwardingMissing, type ModLoaderId, type ModTarget } from "./mod-targets";
import { temurinJre } from "./java-runtime";
import { PAPER_BUILDS, type GameServerBuild } from "./paper";
import { settings } from "../settings";
import { isPaperLineName, TOPOLOGY_NAMES, type LineName, type PaperLineName, type TopologyName, type UpOptions } from "../environment/state";

export type MatrixRole = "current" | "legacy" | "mod";

export interface PlatformLine {
  name: LineName;
  description: string;
  paper: GameServerBuild;
  velocity: VelocityArtifactId | null;
  unavailable: Partial<Record<TopologyName, string>>;
  matrix: MatrixRole;
  loader: ModLoaderId | null;
}

function behindBungeeCord(loader: ModLoaderId, software: string): string {
  return `${software} servers take proxy forwarding only from Velocity (${PROXY_FORWARDING_MODS[loader].installed}); the network topology covers ${software} behind a proxy`;
}

function modBuild(loader: ModLoaderId, target: ModTarget): GameServerBuild {
  const build = loader === "fabric" ? FABRIC_BUILDS.get(target.minecraft) : FORGE_FAMILY_BUILDS[loader].get(target.minecraft);
  if (build === undefined) throw new Error(`no ${loader} build for Minecraft ${target.minecraft}`);
  return build;
}

function modLineDescription(loader: ModLoaderId, build: GameServerBuild): string {
  const server = `${build.software} dedicated server for Minecraft ${build.minecraftVersion}`;
  const gateway = build.botGateway === null ? "" : "; bots join through a ViaProxy gateway";
  return loader === "fabric" ? `${server} with Fabric API, the modl mod, and newest Velocity${gateway}` : `${server} with the modl mod and newest Velocity${gateway}`;
}

function modLine(loader: ModLoaderId, target: ModTarget): PlatformLine {
  const build = modBuild(loader, target);
  const forwarding = proxyForwardingMissing(target);
  return {
    name: modLineName(loader, target),
    description: modLineDescription(loader, build),
    paper: build,
    velocity: "velocityLatest",
    unavailable: { ...(forwarding === null ? {} : { network: forwarding }), "network-bungee": behindBungeeCord(loader, build.software) },
    matrix: "mod",
    loader,
  };
}

export const PAPER_LINES: Record<PaperLineName, PlatformLine> = {
  latest: {
    name: "latest",
    description: "newest Minecraft and Velocity; bots join through ViaBackwards on the servers",
    paper: PAPER_BUILDS.paperLatest,
    velocity: "velocityLatest",
    unavailable: {},
    matrix: "current",
    loader: null,
  },
  "1.21": {
    name: "1.21",
    description: "previous line: Minecraft 1.21, Velocity 3, Java 21 (the minimum for the built-in panel and the modl server)",
    paper: PAPER_BUILDS.paper121,
    velocity: "velocity121",
    unavailable: {},
    matrix: "current",
    loader: null,
  },
  legacy: {
    name: "legacy",
    description: "Minecraft 1.8.8 backends on Java 8; the panel runs on a Java 21 proxy or the separately hosted modl server",
    paper: PAPER_BUILDS.paperLegacy,
    velocity: null,
    unavailable: {
      standalone:
        "Paper 1.8.8 runs on Java 8, which cannot host the built-in panel; the embedded-needs-java-21 scenario checks that refusal on the remote topology",
      network:
        "Paper 1.8.8 has no Velocity modern forwarding, and 1.8 networks run behind BungeeCord, which the network-bungee topology covers",
    },
    matrix: "legacy",
    loader: null,
  },
  folia: {
    name: "folia",
    description: "newest Folia (regionized Paper) and Velocity; bots join through ViaBackwards on the servers",
    paper: PAPER_BUILDS.foliaLatest,
    velocity: "velocityLatest",
    unavailable: {},
    matrix: "current",
    loader: null,
  },
};

const MOD_LINES: readonly PlatformLine[] = MOD_LOADERS.flatMap((loader) => MOD_TARGETS[loader].map((target) => modLine(loader, target)));

function withTestedBots(lines: readonly PlatformLine[]): readonly PlatformLine[] {
  for (const line of lines) requireTestedBotVersion(line.paper.botVersion, line.name);
  return lines;
}

export const LINES: readonly PlatformLine[] = withTestedBots([...Object.values(PAPER_LINES), ...MOD_LINES]);

export function lineChoices(): string[] {
  const modChoices = MOD_LOADERS.map((loader) => {
    const [only, ...others] = MOD_TARGETS[loader];
    return only !== undefined && others.length === 0 ? modLineName(loader, only) : `${loader}-<minecraft>`;
  });
  return [...Object.values(PAPER_LINES).map((line) => line.name), ...modChoices];
}

export function paperLineJava(): string {
  return Object.values(PAPER_LINES).map((line) => `${line.name} ${String(line.paper.java)}`).join(", ");
}

export function lineNamed(name: LineName): PlatformLine {
  if (isPaperLineName(name)) return PAPER_LINES[name];
  const line = MOD_LINES.find((candidate) => candidate.name === name);
  if (line === undefined) throw new Error(`unknown line '${name}'`);
  return line;
}

export function isFabricLine(line: PlatformLine): boolean {
  return line.loader === "fabric";
}

export function isModLine(line: PlatformLine): boolean {
  return line.loader !== null;
}

export type LineChoice = Pick<UpOptions, "line"> & Partial<Pick<UpOptions, "fabricLoader">>;

export function lineOf(options: LineChoice): PlatformLine {
  const line = lineNamed(options.line);
  const loader = options.fabricLoader ?? null;
  if (loader === null || !(line.paper instanceof FabricBuild)) return line;
  return { ...line, paper: line.paper.withLoader(loader) };
}

export function lineTopologies(line: PlatformLine): TopologyName[] {
  return TOPOLOGY_NAMES.filter((topology) => line.unavailable[topology] === undefined);
}

export function botVersion(line: PlatformLine): string {
  return settings().botVersionOverride ?? line.paper.botVersion;
}

export function requireVelocity(line: PlatformLine): VelocityArtifactId {
  if (line.velocity === null) throw new Error(`the ${line.name} line has no Velocity build`);
  return line.velocity;
}

export function requestedJava(options: LineChoice & Pick<UpOptions, "java">): number {
  return options.java ?? lineOf(options).paper.java;
}

export function javaImage(options: LineChoice & Pick<UpOptions, "java">, minimumJava: number): string {
  return temurinJre(Math.max(requestedJava(options), minimumJava));
}

export interface LineSummary {
  line: LineName;
  description: string;
  minecraft: string;
  bots: string;
  server: string;
  paper: string;
  velocity: string | null;
  bungeecord: string;
  java: number;
  topologies: TopologyName[];
  unavailable: Partial<Record<TopologyName, string>>;
}

export function lineSummary(line: PlatformLine): LineSummary {
  return {
    line: line.name,
    description: line.description,
    minecraft: line.paper.minecraftVersion,
    bots: line.paper.botVersion,
    server: line.paper.software,
    paper: line.paper.version,
    velocity: line.velocity === null ? null : ARTIFACTS[line.velocity].version,
    bungeecord: ARTIFACTS.bungeecord.version,
    java: line.paper.java,
    topologies: lineTopologies(line),
    unavailable: line.unavailable,
  };
}
