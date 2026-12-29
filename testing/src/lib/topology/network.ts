import { posix } from "node:path";
import { ARTIFACTS, SOFTWARE_NAMES, type ArtifactId, type ArtifactRef, type ProxyArtifactId } from "../artifacts";
import { readYamlValue, type ProxyBackend } from "../server/config-files";
import { ConsoleCommands, ConsolePatterns } from "../contract/contract";
import { readContainerFile } from "../docker/docker";
import { slotPort, TOPOLOGY_BASE_PORTS } from "../docker/host-slot";
import { panelHostJava } from "../server/java-runtime";
import { lineOf, requireVelocity, type PlatformLine } from "../server/lines";
import { jarEntry, type ForwardingKind } from "../server/paper";
import { LOG_START, type LogMark } from "../console/logs";
import { settings } from "../settings";
import { gameServerJar, requireServer, type MemberDetection, type MinecraftKind, type TopologyName, type UpOptions } from "../environment/state";
import { readTextFile, sleep, type Awaitable } from "../util";
import { bungeecordJvmOptions, cappedMemory, CONTAINER_DATA_DIR, CONTAINER_PORTS, heapMegabytes, javaService, paperService, renderCompose, velocityJvmOptions } from "./compose";
import { replaceServerKey, ServerKeyScopes } from "../panel/server-keys";
import {
  BEHIND_PROXY_MODE,
  embeddedConnectionPatches,
  memberConnectionPatches,
  memberServerFeaturesPatches,
  modlConfigPatches,
} from "./modl-config";
import { ownerSession } from "./owner-api-key";
import {
  connectionFile,
  hasConnectionFile,
  installEmbeddedServer,
  installPlugins,
  modlFolderOf,
  patchConnection,
  writeBungeeFiles,
  writeConnection,
  writeModlConfig,
  writeServerFeatures,
  writeVelocityFiles,
  type ProxyForwarding,
} from "./server-files";
import type { BootContext, BootStep, PrepareContext, ServerSpec, TopologyDefinition } from "./types";
import {
  voiceEnvironment,
  voiceProxyArtifacts,
  voiceProxyJars,
  voiceServerArtifacts,
  voiceServerJars,
  writeVoiceProxyConfig,
} from "../voice/hosts";

const PROXY = "proxy";
const MEMBERS = ["lobby", "survival"] as const;
type MemberName = (typeof MEMBERS)[number];

const BASE_PORTS = TOPOLOGY_BASE_PORTS.network;
const MEMBER_RCON_PORTS: Record<MemberName, number> = { lobby: slotPort(BASE_PORTS.lobbyRcon), survival: slotPort(BASE_PORTS.survivalRcon) };
const MEMBER_PANEL_URL = `http://${PROXY}:${CONTAINER_PORTS.http}`;
const VOICE_PORT = slotPort(BASE_PORTS.voice);

const MEMBER_FAILED = new RegExp(`${ConsolePatterns.pluginFailed.source}|${ConsolePatterns.memberStartFailed.source}`, ConsolePatterns.pluginFailed.flags);
const KEY_NOTICE_TIMEOUT_MS = 30_000;
const KEY_IN_CONTAINER_TIMEOUT_MS = 30_000;
const KEY_IN_CONTAINER_POLL_MS = 500;
const NETWORK_LINK_TIMEOUT_MS = 120_000;

const FIRST_START_MEMBER_NOTICES: readonly RegExp[] = [ConsolePatterns.memberWaitsForKey];

interface ProxyFlavor {
  topology: TopologyName;
  kind: Exclude<MinecraftKind, "paper">;
  label: string;
  proxyJar(line: PlatformLine): ProxyArtifactId;
  packetEvents: ArtifactId;
  forwardingMode: string;
  forwardingKind: ForwardingKind;
  forwarding(context: PrepareContext): ProxyForwarding;
  writeProxyFiles(context: PrepareContext, dir: string, proxyJar: string, backends: ProxyBackend[]): Awaitable<void>;
  jvmOptions(heapMb: number): string[];
}

const VELOCITY: ProxyFlavor = {
  topology: "network",
  kind: "velocity",
  label: SOFTWARE_NAMES.velocity,
  proxyJar: requireVelocity,
  packetEvents: "packeteventsVelocity",
  forwardingMode: "modern forwarding",
  forwardingKind: "velocity",
  forwarding: (context) => ({ kind: "velocity", secret: context.state.forwardingSecret }),
  writeProxyFiles: async (context, dir, proxyJar, backends) => writeVelocityFiles(dir, { velocityJar: proxyJar, secret: context.state.forwardingSecret, backends }),
  jvmOptions: velocityJvmOptions,
};

const BUNGEECORD: ProxyFlavor = {
  topology: "network-bungee",
  kind: "bungeecord",
  label: SOFTWARE_NAMES.bungeecord,
  proxyJar: () => "bungeecord",
  packetEvents: "packeteventsBungeecord",
  forwardingMode: "BungeeCord IP forwarding",
  forwardingKind: "bungeecord",
  forwarding: () => ({ kind: "bungeecord" }),
  writeProxyFiles: (_, dir, _proxyJar, backends) => {
    writeBungeeFiles(dir, { backends });
  },
  jvmOptions: bungeecordJvmOptions,
};

function proxySpec(flavor: ProxyFlavor, options: UpOptions): ServerSpec {
  return {
    name: PROXY,
    kind: flavor.kind,
    role: "proxy",
    service: PROXY,
    memory: settings().embeddedHost,
    ports: { game: slotPort(BASE_PORTS.game), http: slotPort(BASE_PORTS.panel), ...(options.voice === "none" ? {} : { voice: VOICE_PORT }) },
  };
}

function memberSpec(name: MemberName): ServerSpec {
  return {
    name,
    kind: "paper",
    role: "member",
    service: name,
    memory: settings().memberHost,
    ports: { rcon: MEMBER_RCON_PORTS[name] },
  };
}

function proxyPlugins(flavor: ProxyFlavor, context: PrepareContext): string[] {
  const packetEvents = context.state.options.proxyPacketEvents ? [context.artifactPath(flavor.packetEvents)] : [];
  return [...packetEvents, ...voiceProxyJars(context.state.options), context.state.pluginJar];
}

interface MemberConnection {
  mode: unknown;
  url: unknown;
  serverKey: unknown;
}

function readMemberConnection(dir: string): MemberConnection {
  const file = connectionFile(dir);
  return {
    mode: readYamlValue(file, "mode"),
    url: readYamlValue(file, "remote.url"),
    serverKey: readYamlValue(file, "remote.api-key"),
  };
}

function hasServerKey(connection: MemberConnection): boolean {
  return connection.mode === BEHIND_PROXY_MODE && connection.url === MEMBER_PANEL_URL
    && typeof connection.serverKey === "string" && connection.serverKey !== "";
}

export function wrongMemberMode({ server, firstStart, writtenMode }: MemberDetection): string | null {
  if (writtenMode === null || writtenMode === BEHIND_PROXY_MODE) return null;
  return firstStart
    ? `${server} wrote mode: ${writtenMode} instead of ${BEHIND_PROXY_MODE} on its first start, so modl did not detect the proxy forwarding`
    : `${server} has mode: ${writtenMode} instead of ${BEHIND_PROXY_MODE} in its connection.yml`;
}

async function detectMemberMode(context: BootContext, name: MemberName, firstStart: boolean, since: LogMark): Promise<BootStep> {
  const started = Date.now();
  await context.waitForMinecraft(name, since, "none");
  const written = readMemberConnection(requireServer(context.state, name).dataDir);
  const detection: MemberDetection = {
    server: name,
    firstStart,
    writtenMode: typeof written.mode === "string" ? written.mode : null,
    autoDetected: firstStart && written.mode === BEHIND_PROXY_MODE,
  };
  context.state.memberDetection = [...context.state.memberDetection.filter((entry) => entry.server !== name), detection];
  context.save();
  const wrongMode = wrongMemberMode(detection);
  if (wrongMode !== null) throw new Error(wrongMode);
  await context.log(name).waitFor(ConsolePatterns.memberBooted, { since, timeoutMs: settings().bootTimeoutMs, requireRunning: true, failOn: MEMBER_FAILED });
  return { step: `${name} started`, seconds: (Date.now() - started) / 1000, detail: detection };
}

type MemberConnectPath = "reload" | "restart";

export function memberConnectPath(options: Pick<UpOptions, "voice">): MemberConnectPath {
  return options.voice === "none" ? "reload" : "restart";
}

async function waitForConnectionInContainer(context: BootContext, name: MemberName): Promise<void> {
  const { container, dataDir } = requireServer(context.state, name);
  const written = readTextFile(connectionFile(dataDir));
  const path = posix.join(CONTAINER_DATA_DIR, modlFolderOf(dataDir), "connection.yml");
  const deadline = Date.now() + KEY_IN_CONTAINER_TIMEOUT_MS;
  while ((await readContainerFile(container, path)) !== written) {
    if (Date.now() >= deadline) throw new Error(`${name} still sees an older ${path} ${String(KEY_IN_CONTAINER_TIMEOUT_MS)} ms after the harness wrote its server key`);
    await sleep(KEY_IN_CONTAINER_POLL_MS);
  }
}

async function connectByReload(context: BootContext, name: MemberName): Promise<void> {
  await waitForConnectionInContainer(context, name);
  const since = await context.mark(name);
  await context.console(name).send(ConsoleCommands.reloadServerFeatures);
  await context.log(name).waitFor(ConsolePatterns.memberNetworkConnected, {
    since,
    timeoutMs: NETWORK_LINK_TIMEOUT_MS,
    requireRunning: true,
    failOn: ConsolePatterns.memberKeyRejected,
  });
}

async function connectByRestart(context: BootContext, name: MemberName): Promise<void> {
  await context.stopGracefully(name);
  const since = await context.mark(name);
  await context.startExisting(name);
  await context.waitForMinecraft(name, since, "member");
}

async function connectMember(context: BootContext, name: MemberName): Promise<BootStep> {
  const started = Date.now();
  const dir = requireServer(context.state, name).dataDir;
  if (hasServerKey(readMemberConnection(dir))) {
    await context.waitForMinecraft(name, LOG_START, "member");
    return { step: `${name} joined the modl network`, seconds: (Date.now() - started) / 1000, detail: { reconfigured: false } };
  }
  const connectedBy = memberConnectPath(context.state.options);
  if (connectedBy === "reload") {
    await context.log(name).waitFor(ConsolePatterns.memberWaitsForKey, { since: LOG_START, timeoutMs: KEY_NOTICE_TIMEOUT_MS, requireRunning: true });
  }
  const key = await replaceServerKey(context.instance, name, ServerKeyScopes.behindProxy);
  patchConnection(dir, memberConnectionPatches(MEMBER_PANEL_URL, key.secret));
  if (connectedBy === "reload") await connectByReload(context, name);
  else await connectByRestart(context, name);
  return { step: `${name} joined the modl network`, seconds: (Date.now() - started) / 1000, detail: { reconfigured: true, connectedBy, key: key.id } };
}

function networkTopology(flavor: ProxyFlavor): TopologyDefinition {
  return {
    name: flavor.topology,
    description: `${flavor.label} with modl embedded + two of the line's game servers behind it (${MEMBERS.join(", ")}), ${flavor.forwardingMode}`,
    panelPort: slotPort(BASE_PORTS.panel),
    roles: { entry: PROXY, core: PROXY, data: PROXY, notices: PROXY },
    servers: (options: UpOptions) => [proxySpec(flavor, options), ...MEMBERS.map(memberSpec)],
    artifacts: (options: UpOptions): ArtifactRef[] => [
      flavor.proxyJar(lineOf(options)),
      ...lineOf(options).paper.artifacts(flavor.forwardingKind, false),
      ...(options.proxyPacketEvents ? [flavor.packetEvents] : []),
      ...voiceServerArtifacts(options),
      ...voiceProxyArtifacts(options),
    ],
    needsServerJar: () => false,
    expectedBootProblems: FIRST_START_MEMBER_NOTICES,

    async prepare(context: PrepareContext): Promise<void> {
      const proxyDir = requireServer(context.state, PROXY).dataDir;
      await flavor.writeProxyFiles(
        context,
        proxyDir,
        context.artifactPath(flavor.proxyJar(lineOf(context.state.options))),
        MEMBERS.map((name) => ({ name, address: `${name}:${CONTAINER_PORTS.game}` })),
      );
      await installPlugins(proxyDir, proxyPlugins(flavor, context));
      writeVoiceProxyConfig(proxyDir, context.state.options, VOICE_PORT);
      await installEmbeddedServer(proxyDir, context.state.options.updateFixture);
      writeConnection(proxyDir, context.resources.connection,
        embeddedConnectionPatches(context.state.options.presetAdminEmail, context.state.instance.baseUrl));
      writeModlConfig(proxyDir, context.resources.config, modlConfigPatches(PROXY, context.state.options.updateFixture));
      for (const name of MEMBERS) {
        const dir = requireServer(context.state, name).dataDir;
        await lineOf(context.state.options).paper.install({
          dir,
          rconPassword: context.state.rconPassword,
          forwarding: flavor.forwarding(context),
          motd: `modl ${name}`,
          modlJar: gameServerJar(context.state),
          realClient: false,
          extraJars: voiceServerJars(context.state.options),
        });
        writeServerFeatures(dir, context.resources.serverFeatures, memberServerFeaturesPatches(name));
      }
    },

    compose(context: PrepareContext): string {
      const proxyJar = flavor.proxyJar(lineOf(context.state.options));
      const proxy = proxySpec(flavor, context.state.options);
      const voice = voiceEnvironment(context.state.options, context.state.forwardingSecret);
      const services: Record<string, object> = {
        [PROXY]: javaService({
          state: context.state,
          spec: proxy,
          minimumJava: panelHostJava(ARTIFACTS[proxyJar].java),
          entry: jarEntry(context.artifactPath(proxyJar)),
          jvmOptions: flavor.jvmOptions(heapMegabytes(cappedMemory(proxy))),
          serverArgs: "",
          environment: voice,
          pterodactyl: true,
        }),
      };
      for (const name of MEMBERS) {
        services[name] = paperService({ state: context.state, spec: memberSpec(name), hostsPanel: false, environment: voice });
      }
      return renderCompose(context.state, services);
    },

    async boot(context: BootContext): Promise<BootStep[]> {
      const firstStarts = MEMBERS.map((name) => ({ name, firstStart: !hasConnectionFile(requireServer(context.state, name).dataDir) }));
      const proxySince = await context.mark(PROXY);
      const members = await Promise.all(firstStarts.map(async (member) => ({ ...member, since: await context.mark(member.name) })));
      await context.composeUp([PROXY, ...MEMBERS]);
      const proxySeconds = await context.waitForMinecraft(PROXY, proxySince, "core");
      const panelSeconds = await context.waitForPanel();
      const memberSteps = await Promise.all(members.map(async (member) => detectMemberMode(context, member.name, member.firstStart, member.since)));
      return [
        { step: `${flavor.label} booted with modl embedded`, seconds: proxySeconds },
        { step: "panel healthy", seconds: panelSeconds, detail: { panel: context.instance.baseUrl } },
        ...memberSteps,
      ];
    },

    async connect(context: BootContext): Promise<BootStep[]> {
      const owner = await ownerSession(context);
      const memberSteps = await Promise.all(MEMBERS.map(async (name) => connectMember(context, name)));
      return [owner, ...memberSteps];
    },
  };
}

export const network = networkTopology(VELOCITY);
export const networkBungee = networkTopology(BUNGEECORD);
