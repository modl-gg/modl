import { mkdirSync, writeFileSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { yamlText } from "../server/config-files";
import { harnessLabels } from "../docker/docker";
import { HARNESS_SLOT, subnetOctetInSlot } from "../docker/host-slot";
import { panelHostJava } from "../server/java-runtime";
import { javaImage, lineOf } from "../server/lines";
import { CHECKOUT_ID, CONTAINER_ASSETS_DIR, HARNESS_LANE } from "../paths";
import { hostUser, settings, type MemoryProfile } from "../settings";
import type { ServerEntry } from "../server/paper";
import { entryGamePort, requireServer, type EnvironmentState, type TopologyName } from "../environment/state";
import { BOT_GATEWAY_SERVICE, botGatewayService, botGatewayVersion } from "./bot-gateway";
import { activeProcessorCount } from "./cpu-budget";
import { RELEASE_MIRROR_SERVICE, releaseMirrorEnvironment, releaseMirrorService } from "./release-mirror";
import type { ServerSpec } from "./types";
import { runsVoiceRelay, VOICE_RELAY_SERVICE, voiceRelayService } from "./voice-relay";

export const CONTAINER_PORTS = { game: 25565, rcon: 25575, http: 8080 } as const;

export const CONTAINER_DATA_DIR = "/data";

const CONTAINER_ACCOUNT = "container";

function identityDir(state: EnvironmentState): string {
  return join(dirname(state.composeFile), "identity");
}

export function identityMounts(dir: string): string[] {
  return [`${join(dir, "passwd")}:/etc/passwd:ro`, `${join(dir, "group")}:/etc/group:ro`];
}

export function writeIdentityFiles(dir: string): void {
  const [uid, gid] = hostUser().split(":");
  mkdirSync(dir, { recursive: true });
  writeFileSync(join(dir, "passwd"), `root:x:0:0:root:/root:/bin/sh\n${CONTAINER_ACCOUNT}:x:${uid ?? ""}:${gid ?? ""}:${CONTAINER_ACCOUNT}:${CONTAINER_DATA_DIR}:/bin/sh\n`);
  writeFileSync(join(dir, "group"), `root:x:0:\n${CONTAINER_ACCOUNT}:x:${gid ?? ""}:\n`);
}

function identityVolumes(state: EnvironmentState): string[] {
  return identityMounts(identityDir(state));
}

export function writeContainerIdentity(state: EnvironmentState): void {
  writeIdentityFiles(identityDir(state));
}

export function containerName(topology: TopologyName, server: string): string {
  return `${projectName(topology)}-${server}`;
}

export function projectName(topology: TopologyName): string {
  return HARNESS_LANE === null ? `modl-testing-${CHECKOUT_ID}-${topology}` : `modl-testing-${CHECKOUT_ID}-${HARNESS_LANE}-${topology}`;
}

function isPublished(port: number | undefined): port is number {
  return port !== undefined && port !== 0;
}

function publishedPorts(spec: ServerSpec, gatewayServesGame: boolean): string[] {
  const mappings: string[] = [];
  const { game, rcon, http, voice } = spec.ports;
  if (isPublished(game) && !gatewayServesGame) mappings.push(`127.0.0.1:${game}:${CONTAINER_PORTS.game}`);
  if (isPublished(rcon)) mappings.push(`127.0.0.1:${rcon}:${CONTAINER_PORTS.rcon}`);
  if (isPublished(http)) mappings.push(`127.0.0.1:${http}:${CONTAINER_PORTS.http}`);
  if (isPublished(voice)) mappings.push(`127.0.0.1:${voice}:${voice}/udp`);
  return mappings;
}

export interface JavaService {
  state: EnvironmentState;
  spec: ServerSpec;
  minimumJava: number;
  entry: ServerEntry;
  jvmOptions: string[];
  serverArgs: string;
  extraVolumes?: string[];
  environment?: Record<string, string>;
  pterodactyl: boolean;
}

const MEMORY_LIMIT = /^(\d+)([mg])$/i;

export function memoryMegabytes(limit: string): number {
  const match = MEMORY_LIMIT.exec(limit);
  if (!match?.[1] || !match[2]) throw new Error(`memory limit '${limit}' must look like 3g or 2048m`);
  return Number(match[1]) * (match[2].toLowerCase() === "g" ? 1024 : 1);
}

const MIN_HEAP_MB = 256;

export function heapMegabytes(memory: MemoryProfile): number {
  const heapMb = memoryMegabytes(memory.limit) - memory.nonHeapMb;
  if (heapMb < MIN_HEAP_MB) {
    throw new Error(`memory limit '${memory.limit}' leaves ${String(heapMb)} MB of heap after the ${String(memory.nonHeapMb)} MB non-heap reserve; at least ${String(MIN_HEAP_MB)} MB is needed`);
  }
  return heapMb;
}

export function cappedMemory(spec: ServerSpec): MemoryProfile {
  if (spec.memory === null) throw new Error(`${spec.name} has no memory limit to size its heap from`);
  return spec.memory;
}

function pterodactylEnvironment(spec: ServerSpec): Record<string, string> {
  return {
    SERVER_IP: "0.0.0.0",
    SERVER_PORT: String(CONTAINER_PORTS.game),
    ...(spec.memory ? { SERVER_MEMORY: String(memoryMegabytes(spec.memory.limit)) } : {}),
  };
}

function pterodactylConstraints(spec: ServerSpec): Record<string, unknown> {
  const harness = settings();
  return {
    read_only: true,
    mem_limit: spec.memory?.limit,
    memswap_limit: spec.memory?.limit,
    pids_limit: harness.pidsLimit,
    tmpfs: [`/tmp:size=${harness.tmpSize},mode=1777,exec`],
    cap_drop: ["ALL"],
    security_opt: ["no-new-privileges:true"],
  };
}

export function entryEnvironment(entry: ServerEntry): Record<string, string> {
  const file = `/server/${basename(entry.file)}`;
  switch (entry.kind) {
    case "jar":
      return { SERVER_JAR: file };
    case "argument-file":
      return { SERVER_ARGUMENT_FILE: file };
  }
}

export function entryVolume(entry: ServerEntry): string {
  return `${dirname(entry.file)}:/server:ro`;
}

function gameThroughGateway(state: EnvironmentState, spec: ServerSpec): boolean {
  return spec.name === state.entryServer && botGatewayVersion(state.options) !== null;
}

export interface GatewayPlacement {
  entryService: string;
  service(backendHost: string): Record<string, unknown>;
}

function botGateway(state: EnvironmentState): GatewayPlacement | null {
  const version = botGatewayVersion(state.options);
  if (version === null) return null;
  return {
    entryService: requireServer(state, state.entryServer).service,
    service: (backendHost) => botGatewayService({
      container: containerName(state.topology, BOT_GATEWAY_SERVICE),
      backendHost,
      backendPort: CONTAINER_PORTS.game,
      listenPort: CONTAINER_PORTS.game,
      hostPort: entryGamePort(state),
    }, version, state.helperCpus[BOT_GATEWAY_SERVICE]),
  };
}

function cpuLimit(cpus: number | null): Record<string, unknown> {
  return cpus === null ? {} : { cpus };
}

function processorOptions(cpus: number | null): string[] {
  return cpus === null ? [] : [`-XX:ActiveProcessorCount=${String(activeProcessorCount(cpus))}`];
}

export function javaService(service: JavaService): Record<string, unknown> {
  const server = requireServer(service.state, service.spec.name);
  return {
    image: javaImage(service.state.options, service.minimumJava),
    container_name: server.container,
    labels: harnessLabels(),
    user: hostUser(),
    working_dir: CONTAINER_DATA_DIR,
    entrypoint: ["/bin/sh", "/modl-testing/run.sh"],
    environment: {
      ...entryEnvironment(service.entry),
      JVM_OPTS: [...processorOptions(server.cpus), ...service.jvmOptions].join(" "),
      SERVER_ARGS: service.serverArgs,
      ...(service.pterodactyl ? pterodactylEnvironment(service.spec) : {}),
      ...releaseMirrorEnvironment(service.state.options.updateFixture),
      ...service.environment,
    },
    volumes: [
      `${server.dataDir}:${CONTAINER_DATA_DIR}`,
      `${CONTAINER_ASSETS_DIR}:/modl-testing:ro`,
      entryVolume(service.entry),
      ...identityVolumes(service.state),
      ...(service.extraVolumes ?? []),
    ],
    ports: publishedPorts(service.spec, gameThroughGateway(service.state, service.spec)),
    stop_grace_period: "60s",
    restart: "no",
    ...cpuLimit(server.cpus),
    ...(service.pterodactyl ? pterodactylConstraints(service.spec) : {}),
  };
}

export interface PaperService {
  state: EnvironmentState;
  spec: ServerSpec;
  hostsPanel: boolean;
  environment?: Record<string, string>;
}

export function paperService(service: PaperService): Record<string, unknown> {
  const paper = lineOf(service.state.options).paper;
  const launch = paper.launch(heapMegabytes(cappedMemory(service.spec)));
  return javaService({
    state: service.state,
    spec: service.spec,
    minimumJava: service.hostsPanel ? panelHostJava(paper.java) : paper.java,
    entry: launch.entry,
    jvmOptions: launch.jvmOptions,
    serverArgs: launch.serverArgs,
    extraVolumes: launch.extraVolumes,
    ...(service.environment === undefined ? {} : { environment: service.environment }),
    pterodactyl: true,
  });
}

export function velocityJvmOptions(heapMb: number): string[] {
  return ["-Xms256M", `-Xmx${heapMb}M`, "-XX:+UseG1GC", "-Djava.awt.headless=true", "-Dterminal.jline=false", "-Dterminal.ansi=false"];
}

export function bungeecordJvmOptions(heapMb: number): string[] {
  return ["-Xms256M", `-Xmx${heapMb}M`, "-XX:+UseG1GC", "-Djava.awt.headless=true", "-Djline.terminal=jline.UnsupportedTerminal"];
}

export function backendJvmOptions(heapMb: number): string[] {
  return [`-Xmx${heapMb}M`, "-XX:+UseG1GC", "-XX:+ExitOnOutOfMemoryError"];
}

export interface ComposeInclude {
  path: string[];
  project_directory: string;
}

const TOPOLOGY_SUBNETS: Record<TopologyName, number> = {
  standalone: 10,
  network: 20,
  "network-bungee": 30,
  remote: 40,
};
const FIRST_STATIC_HOST = 10;

export function topologySubnet(topology: TopologyName, slot: number = HARNESS_SLOT): string {
  return `10.231.${String(subnetOctetInSlot(TOPOLOGY_SUBNETS[topology], slot))}`;
}

export function addressedServices(subnet: string, services: Record<string, object>, gateway: GatewayPlacement | null): Record<string, object> {
  const names = [...Object.keys(services), ...(gateway === null ? [] : [BOT_GATEWAY_SERVICE])];
  const addressOf = (name: string): string => {
    const index = names.indexOf(name);
    if (index < 0) throw new Error(`the bot gateway's entry service ${name} is not in this compose file (services: ${names.join(", ")})`);
    return `${subnet}.${String(FIRST_STATIC_HOST + index)}`;
  };
  const all: Record<string, object> = gateway === null ? services : { ...services, [BOT_GATEWAY_SERVICE]: gateway.service(addressOf(gateway.entryService)) };
  return Object.fromEntries(
    Object.entries(all).map(([name, service]) => [name, { ...service, networks: { default: { ipv4_address: addressOf(name) } } }]),
  );
}

function voiceRelay(state: EnvironmentState): Record<string, object> {
  if (!runsVoiceRelay(state.options)) return {};
  const voiced = Object.values(state.servers).filter((server) => server.voicePort !== null);
  const [host, ...others] = voiced;
  if (host === undefined || host.voicePort === null || others.length > 0) throw new Error(`a voice environment publishes its voice port on exactly one server, not on ${String(voiced.length)}`);
  return {
    [VOICE_RELAY_SERVICE]: voiceRelayService({
      container: containerName(state.topology, VOICE_RELAY_SERVICE),
      targetHost: host.service,
      port: host.voicePort,
    }, state.helperCpus[VOICE_RELAY_SERVICE]),
  };
}

export function renderCompose(state: EnvironmentState, services: Record<string, object>, include: ComposeInclude[] = []): string {
  const mirror = state.options.updateFixture ? { [RELEASE_MIRROR_SERVICE]: releaseMirrorService(state.project, state.helperCpus[RELEASE_MIRROR_SERVICE]) } : {};
  const prefix = topologySubnet(state.topology);
  return yamlText({
    name: state.project,
    ...(include.length > 0 ? { include } : {}),
    services: addressedServices(prefix, { ...services, ...mirror, ...voiceRelay(state) }, botGateway(state)),
    networks: {
      default: {
        labels: harnessLabels(),
        ipam: { config: [{ subnet: `${prefix}.0/24`, ip_range: `${prefix}.128/25` }] },
      },
    },
  });
}
