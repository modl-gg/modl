import { ARTIFACTS, type ArtifactId, type VelocityArtifactId } from "./artifacts";
import { temurinJre } from "./java-runtime";
import { PAPER_BUILDS, type PaperBuild } from "./paper";
import { settings } from "./settings";
import { TOPOLOGY_NAMES, type LineName, type TopologyName, type UpOptions } from "./state";

export interface BotAccess {
  version: string;
  serverPlugins: readonly ArtifactId[];
}

export interface PlatformLine {
  name: LineName;
  description: string;
  paper: PaperBuild;
  velocity: VelocityArtifactId | null;
  bots: BotAccess;
  unavailable: Partial<Record<TopologyName, string>>;
}

const NEWEST_BOT_VERSION = "26.1";

const VIA_BACKWARDS: readonly ArtifactId[] = ["viaversion", "viabackwards"];

const BOTS_THROUGH_VIA: BotAccess = { version: NEWEST_BOT_VERSION, serverPlugins: VIA_BACKWARDS };

function nativeBots(paper: PaperBuild): BotAccess {
  return { version: paper.minecraftVersion, serverPlugins: [] };
}

export const LINES: Record<LineName, PlatformLine> = {
  latest: {
    name: "latest",
    description: "newest Minecraft and Velocity; bots join through ViaBackwards on the servers",
    paper: PAPER_BUILDS.paperLatest,
    velocity: "velocityLatest",
    bots: BOTS_THROUGH_VIA,
    unavailable: {},
  },
  "1.21": {
    name: "1.21",
    description: "previous line: Minecraft 1.21, Velocity 3, Java 21 (the minimum for the built-in panel and the modl server)",
    paper: PAPER_BUILDS.paper121,
    velocity: "velocity121",
    bots: nativeBots(PAPER_BUILDS.paper121),
    unavailable: {},
  },
  legacy: {
    name: "legacy",
    description: "Minecraft 1.8.8 backends on Java 8; the panel runs on a Java 21 proxy or the separately hosted modl server",
    paper: PAPER_BUILDS.paperLegacy,
    velocity: null,
    bots: nativeBots(PAPER_BUILDS.paperLegacy),
    unavailable: {
      standalone:
        "Paper 1.8.8 runs on Java 8, which cannot host the built-in panel; the embedded-needs-java-21 scenario checks that refusal on the remote topology",
      network:
        "Paper 1.8.8 has no Velocity modern forwarding, and 1.8 networks run behind BungeeCord, which the network-bungee topology covers",
    },
  },
  folia: {
    name: "folia",
    description: "newest Folia (regionized Paper) and Velocity; bots join through ViaBackwards on the servers",
    paper: PAPER_BUILDS.foliaLatest,
    velocity: "velocityLatest",
    bots: BOTS_THROUGH_VIA,
    unavailable: {},
  },
};

export function lineOf(options: Pick<UpOptions, "line">): PlatformLine {
  return LINES[options.line];
}

export function lineTopologies(line: PlatformLine): TopologyName[] {
  return TOPOLOGY_NAMES.filter((topology) => line.unavailable[topology] === undefined);
}

export function paperPlugins(line: PlatformLine, extra: readonly ArtifactId[] = []): ArtifactId[] {
  return [...new Set<ArtifactId>(["packeteventsSpigot", ...line.bots.serverPlugins, ...extra])];
}

export function botVersion(line: PlatformLine): string {
  return settings().botVersionOverride ?? line.bots.version;
}

export function requireVelocity(line: PlatformLine): VelocityArtifactId {
  if (line.velocity === null) throw new Error(`the ${line.name} line has no Velocity build`);
  return line.velocity;
}

export function requestedJava(options: Pick<UpOptions, "line" | "java">): number {
  return options.java ?? lineOf(options).paper.java;
}

export function javaImage(options: Pick<UpOptions, "line" | "java">, minimumJava: number): string {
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
    bots: line.bots.version,
    server: line.paper.software,
    paper: line.paper.version,
    velocity: line.velocity === null ? null : ARTIFACTS[line.velocity].version,
    bungeecord: ARTIFACTS.bungeecord.version,
    java: line.paper.java,
    topologies: lineTopologies(line),
    unavailable: line.unavailable,
  };
}
