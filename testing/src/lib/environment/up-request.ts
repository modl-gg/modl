import { z } from "zod";
import { newestFabricLoader, requireFabricLoaderVersion } from "../server/fabric";
import { JAVA_FEATURE_VERSION, NEWEST_TESTED_JAVA } from "../server/java-runtime";
import { isFabricLine, lineChoices, lineNamed, paperLineJava, type PlatformLine } from "../server/lines";
import type { Logger } from "../log";
import { DEFAULT_LINE, DEFAULT_REMOTE_BACKEND, isTopologyName, LINE_NAMES, REMOTE_BACKEND_KINDS, TOPOLOGY_NAMES, VOICE_HOSTS, type TopologyName, type UpOptions } from "./state";
import { voiceHostUnavailable } from "../voice/hosts";

export const NEWEST_FABRIC_LOADER = "newest";

function choiceList(choices: readonly string[]): string {
  const last = choices.at(-1) ?? "";
  return choices.length < 2 ? last : `${choices.slice(0, -1).join(", ")}, or ${last}`;
}

export const UP_REQUEST_FIELDS = z.object({
  line: z
    .enum(LINE_NAMES)
    .optional()
    .describe(`platform line, latest by default: ${choiceList(lineChoices())}; legacy is Minecraft 1.8.8 on Java 8, folia runs Folia instead of Paper, and the mod lines run a Fabric, NeoForge, or Forge dedicated server with the modl mod; see mc_lines`),
  fresh: z.boolean().optional().describe("remove the topology's data first and boot from scratch"),
  adminEmail: z.string().optional().describe("preset the owner email instead of claiming with the setup code"),
  backend: z.enum(REMOTE_BACKEND_KINDS).optional().describe("remote topology: server jar (default) or the repository compose stack"),
  proxyPacketEvents: z.boolean().optional().describe("network topologies: install PacketEvents on the proxy (default true)"),
  java: z
    .string()
    .regex(JAVA_FEATURE_VERSION)
    .optional()
    .describe(`Java feature version for the servers, at least the line's (${paperLineJava()}; the mod lines take theirs from targets.json); servers that need more keep their minimum`),
  fabricLoader: z.string().optional().describe(`Fabric lines only: a Fabric Loader version, or ${NEWEST_FABRIC_LOADER} for the newest stable release, instead of the version catalog's`),
  deferSetup: z.boolean().optional().describe("leave the claim or owner sign-in to a scenario or the panel; network and remote then connect their servers on mc_connect"),
  updateFixture: z.boolean().optional().describe("build and sign test releases and add their mirror; the update scenarios need it"),
  realClient: z.boolean().optional().describe("add ViaVersion and ViaBackwards to the standalone Paper for a newer real client"),
  voice: z
    .enum(VOICE_HOSTS)
    .optional()
    .describe("voice chat plugin on the Minecraft servers, none by default: svc (Simple Voice Chat, with its proxy plugin on networks) or plasmo (Plasmo Voice, with its proxy addon on Velocity)"),
});

export type UpRequestFields = z.infer<typeof UP_REQUEST_FIELDS>;

export type UpRequest = UpRequestFields & { topology: string };

function requireTopologyOnLine(line: PlatformLine, topology: TopologyName): void {
  const reason = line.unavailable[topology];
  if (reason !== undefined) throw new Error(`the ${line.name} line has no ${topology} topology: ${reason}`);
}

function javaOverride(line: PlatformLine, version: string | undefined): number | null {
  if (version === undefined) return null;
  if (!JAVA_FEATURE_VERSION.test(version)) throw new Error(`--java takes a Java feature version such as ${line.paper.java} or ${String(NEWEST_TESTED_JAVA)}, got '${version}'`);
  const java = Number(version);
  if (java < line.paper.java) throw new Error(`${line.paper.software} ${line.paper.version} on the ${line.name} line needs Java ${line.paper.java} or newer, got --java ${version}`);
  return java;
}

function requireFabricLine(line: PlatformLine): void {
  if (!isFabricLine(line)) throw new Error(`--fabric-loader applies only to Fabric lines, not ${line.name}`);
}

function fabricLoaderOverride(line: PlatformLine, version: string | undefined): string | null {
  if (version === undefined) return null;
  requireFabricLine(line);
  return requireFabricLoaderVersion(version);
}

export function upOptions(request: UpRequest): UpOptions {
  if (!isTopologyName(request.topology)) throw new Error(`unknown topology '${request.topology}' (${TOPOLOGY_NAMES.join(", ")})`);
  const line = lineNamed(request.line ?? DEFAULT_LINE);
  requireTopologyOnLine(line, request.topology);
  const options: UpOptions = {
    topology: request.topology,
    fresh: request.fresh ?? false,
    presetAdminEmail: request.adminEmail ?? null,
    remoteBackend: request.backend ?? DEFAULT_REMOTE_BACKEND,
    proxyPacketEvents: request.proxyPacketEvents ?? true,
    line: line.name,
    java: javaOverride(line, request.java),
    fabricLoader: fabricLoaderOverride(line, request.fabricLoader),
    deferSetup: request.deferSetup ?? false,
    updateFixture: request.updateFixture ?? false,
    realClient: request.realClient ?? false,
    voice: request.voice ?? "none",
  };
  const voiceUnavailable = voiceHostUnavailable(options);
  if (voiceUnavailable !== null) throw new Error(`--voice ${options.voice}: ${voiceUnavailable}`);
  return options;
}

export async function resolvedUpOptions(request: UpRequest, logger: Logger): Promise<UpOptions> {
  if (request.fabricLoader !== NEWEST_FABRIC_LOADER) return upOptions(request);
  requireFabricLine(lineNamed(upOptions({ ...request, fabricLoader: undefined }).line));
  const newest = await newestFabricLoader();
  logger.info(`the newest Fabric Loader release is ${newest}`);
  return upOptions({ ...request, fabricLoader: newest });
}
