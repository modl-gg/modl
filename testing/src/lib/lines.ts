import { ARTIFACTS, type VelocityArtifactId } from "./artifacts";
import { FABRIC_BUILDS, FabricBuild } from "./fabric";
import { temurinJre } from "./java-runtime";
import { PAPER_BUILDS, type GameServerBuild } from "./paper";
import { settings } from "./settings";
import { TOPOLOGY_NAMES, type FabricLineName, type LineName, type TopologyName, type UpOptions } from "./state";

export interface PlatformLine {
  name: LineName;
  description: string;
  paper: GameServerBuild;
  velocity: VelocityArtifactId | null;
  unavailable: Partial<Record<TopologyName, string>>;
}

const FABRIC_BEHIND_BUNGEECORD =
  "Fabric servers take proxy forwarding only from Velocity (FabricProxy-Lite); the network topology covers Fabric behind a proxy";

function fabricLine(name: FabricLineName, minecraft: keyof typeof FABRIC_BUILDS): PlatformLine {
  return {
    name,
    description: `Fabric dedicated server for Minecraft ${minecraft} with Fabric API, the modl mod, and newest Velocity`,
    paper: FABRIC_BUILDS[minecraft],
    velocity: "velocityLatest",
    unavailable: { "network-bungee": FABRIC_BEHIND_BUNGEECORD },
  };
}

export const LINES: Record<LineName, PlatformLine> = {
  latest: {
    name: "latest",
    description: "newest Minecraft and Velocity; bots join through ViaBackwards on the servers",
    paper: PAPER_BUILDS.paperLatest,
    velocity: "velocityLatest",
    unavailable: {},
  },
  "1.21": {
    name: "1.21",
    description: "previous line: Minecraft 1.21, Velocity 3, Java 21 (the minimum for the built-in panel and the modl server)",
    paper: PAPER_BUILDS.paper121,
    velocity: "velocity121",
    unavailable: {},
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
  },
  folia: {
    name: "folia",
    description: "newest Folia (regionized Paper) and Velocity; bots join through ViaBackwards on the servers",
    paper: PAPER_BUILDS.foliaLatest,
    velocity: "velocityLatest",
    unavailable: {},
  },
  "fabric-1.20.1": fabricLine("fabric-1.20.1", "1.20.1"),
  "fabric-1.21.1": fabricLine("fabric-1.21.1", "1.21.1"),
  "fabric-1.21.4": fabricLine("fabric-1.21.4", "1.21.4"),
  "fabric-1.21.11": fabricLine("fabric-1.21.11", "1.21.11"),
  "fabric-26.2": fabricLine("fabric-26.2", "26.2"),
  "fabric-26.3": fabricLine("fabric-26.3", "26.3"),
  "fabric-26.4": fabricLine("fabric-26.4", "26.4"),
};

export function isFabricLine(line: PlatformLine): boolean {
  return line.paper instanceof FabricBuild;
}

export function lineOf(options: Pick<UpOptions, "line">): PlatformLine {
  return LINES[options.line];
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
