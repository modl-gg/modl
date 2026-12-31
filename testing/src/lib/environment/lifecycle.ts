import { existsSync, mkdirSync } from "node:fs";
import { join } from "node:path";
import { artifactPath, ensureArtifacts } from "../artifacts";
import { botDaemonRunning, stopBotDaemon } from "../bot/daemon-client";
import { foreignPorts } from "../docker/busy-ports";
import type { ConsoleProblem } from "../console/console-policy";
import { compose, containerState, dockerAvailability, forceRemoveProject, harnessRunContainers, portHolders, projectResources, type PortHolder } from "../docker/docker";
import { Environment, secondsSince, type StopReport } from "./environment";
import { lineOf } from "../server/lines";
import type { Logger } from "../log";
import { forgetLogStreams } from "../console/log-stream";
import { busyPorts, hostPortText, type HostPort } from "../docker/ports";
import { activeReleaseDir, HARNESS_LANE, HARNESS_ROOT, MARKS_FILE, RELEASE_MIRROR_DIR, RUNTIME_DIR, serverDataDir, topologyRuntimeDir } from "../paths";
import { requireModJar, requirePluginJar, requireServerJar } from "../product";
import { activateBaseRelease, prepareReleaseFixtures } from "../release-fixtures";
import { settings } from "../settings";
import {
  clearState,
  entryGamePort,
  instanceCredentials,
  isMinecraftKind,
  keepInstanceCredentials,
  keptInstanceCredentials,
  NO_INSTANCE_CREDENTIALS,
  readState,
  saveState,
  TOPOLOGY_NAMES,
  type EnvironmentState,
  type InstanceCredentials,
  type ServerState,
  type TopologyName,
  type UpOptions,
} from "./state";
import { containerName, projectName, writeContainerIdentity } from "../topology/compose";
import { budgetedContainers, containerCpus, helperContainers } from "../topology/cpu-budget";
import { publishedPorts, TOPOLOGIES } from "../topology/index";
import { BOT_GATEWAY_SERVICE, botGatewayVersion, waitForBotGateway } from "../topology/bot-gateway";
import { ReleaseMirror } from "../topology/release-mirror";
import { runsVoiceRelay, VOICE_RELAY_SERVICE, waitForVoiceRelay } from "../topology/voice-relay";
import { loadPluginResources, removeInstalledJars } from "../topology/server-files";
import type { BootStep, PrepareContext, TopologyDefinition } from "../topology/types";
import { errorMessage, randomSecret, removePath, sleep, writeText } from "../util";

interface ProductJars {
  plugin: string;
  mod: string | null;
  server: string | null;
}

function buildState(
  definition: TopologyDefinition,
  options: UpOptions,
  jars: ProductJars,
  reuse: EnvironmentState | null,
  credentials: InstanceCredentials,
): EnvironmentState {
  const topology = definition.name;
  const specs = definition.servers(options);
  const cpus = containerCpus(budgetedContainers(specs, options), settings().cpuBudget);
  const servers = Object.fromEntries(
    specs.map((spec) => [
      spec.name,
      {
        name: spec.name,
        kind: spec.kind,
        role: spec.role,
        service: spec.service,
        container: containerName(topology, spec.name),
        dataDir: serverDataDir(topology, options.line, spec.name),
        dataMount: spec.dataMount ?? "host",
        gamePort: spec.ports.game ?? null,
        rconPort: spec.ports.rcon ?? null,
        httpPort: spec.ports.http ?? null,
        voicePort: spec.ports.voice ?? null,
        hasConsole: isMinecraftKind(spec.kind),
        cpus: cpus.get(spec.name) ?? null,
      } satisfies ServerState,
    ]),
  );
  return {
    topology,
    project: projectName(topology),
    composeFile: join(topologyRuntimeDir(topology, options.line), "compose.yml"),
    options,
    createdAt: reuse?.createdAt ?? new Date().toISOString(),
    bootedAt: null,
    entryServer: definition.roles.entry,
    coreServer: definition.roles.core,
    dataServer: definition.roles.data,
    rconPassword: reuse?.rconPassword ?? randomSecret(12),
    forwardingSecret: reuse?.forwardingSecret ?? randomSecret(24),
    pluginJar: jars.plugin,
    modJar: jars.mod,
    serverJar: jars.server,
    servers,
    instance: {
      baseUrl: `http://127.0.0.1:${definition.panelPort}`,
      noticeServer: definition.roles.notices,
      ownerEmail: options.presetAdminEmail ?? settings().ownerEmail,
      presetAdmin: options.presetAdminEmail !== null,
      ...instanceCredentials(credentials),
    },
    memberDetection: reuse?.memberDetection ?? [],
    connectPending: true,
    restartOwed: {},
    helperCpus: Object.fromEntries(helperContainers(options).flatMap(({ name }) => {
      const share = cpus.get(name);
      return share === undefined ? [] : [[name, share] as const];
    })),
  };
}

async function bootSteps(definition: TopologyDefinition, environment: Environment, options: UpOptions): Promise<BootStep[]> {
  const booted = await definition.boot(environment.bootContext());
  return options.deferSetup ? booted : [...booted, ...(await environment.connectServers())];
}

async function productJars(definition: TopologyDefinition, options: UpOptions, logger: Logger): Promise<ProductJars> {
  const { loader } = lineOf(options);
  if (!options.updateFixture) {
    return { plugin: requirePluginJar(), mod: loader === null ? null : requireModJar(loader), server: definition.needsServerJar(options) ? requireServerJar() : null };
  }
  await prepareReleaseFixtures(logger);
  mkdirSync(RELEASE_MIRROR_DIR, { recursive: true });
  return activateBaseRelease(activeReleaseDir(options.topology, options.line), loader);
}

export interface UpReport {
  topology: string;
  project: string;
  entry: string;
  panel: string;
  servers: Record<string, { container: string; gamePort: number | null; rconPort: number | null; httpPort: number | null }>;
  steps: BootStep[];
  totalSeconds: number;
  problems: ConsoleProblem[];
}

function holderText(holder: PortHolder): string {
  const origin = holder.origin;
  switch (origin.kind) {
    case "foreign":
      return `container ${holder.container}, not started by this harness`;
    case "harness-before-checkout-ids":
      return `container ${holder.container}, started by a harness from before checkout ids; remove it with ${origin.project === "" ? `docker rm -f ${holder.container}` : `docker compose -p ${origin.project} down`}`;
    case "checkout":
      return origin.path === HARNESS_ROOT
        ? `container ${holder.container} of this checkout's ${origin.lane} lane`
        : `container ${holder.container} of the harness checkout ${origin.path} (lane ${origin.lane}); run down there`;
  }
}

function busyPortsProblem(busy: readonly HostPort[], holders: readonly PortHolder[]): string {
  const ports = busy.map((port) => {
    const held = holders.filter((holder) => holder.port === port);
    return held.length === 0 ? `${hostPortText(port)} (not a Docker container)` : `${hostPortText(port)} (${held.map(holderText).join("; ")})`;
  });
  return `host ports already in use: ${ports.join(", ")}; run down, or free them`;
}

export function requireNoEnvironment(reason: string): void {
  const running = readState();
  if (running !== null) throw new Error(`the ${running.topology} topology is up; run down first (${reason})`);
}

export async function up(options: UpOptions, logger: Logger): Promise<UpReport> {
  forgetLogStreams();
  const definition = TOPOLOGIES[options.topology];
  const existing = readState();
  if (existing && existing.topology !== options.topology) {
    throw new Error(`the ${existing.topology} topology is up; run down first (one environment at a time)`);
  }
  const otherLine = existing !== null && existing.options.line !== options.line;
  if (existing && otherLine) logger.info(`stopping the ${existing.options.line} line to start the ${options.line} line; each line keeps its own data`);
  if (existing && (otherLine || options.fresh)) await down({ keepData: true }, logger);
  if (options.fresh) {
    await forceRemoveProject(projectName(options.topology), { keepVolumes: false });
    removePath(topologyRuntimeDir(options.topology, options.line));
  }
  const reuse = options.fresh || otherLine ? null : existing;
  const credentials = reuse?.instance ?? (options.fresh ? null : keptInstanceCredentials(options.topology, options.line)) ?? NO_INSTANCE_CREDENTIALS;
  const docker = await dockerAvailability();
  if (!docker.ok) throw new Error(`Docker is not reachable: ${docker.error}`);
  const busy = await busyPorts(publishedPorts(definition, options));
  const holders = await portHolders(busy);
  const foreign = foreignPorts(busy, holders, projectName(definition.name));
  if (foreign.length > 0) throw new Error(busyPortsProblem(foreign, holders));
  await ensureArtifacts(definition.artifacts(options), logger);
  await lineOf(options).paper.prepare(logger);
  const jars = await productJars(definition, options, logger);
  const state = buildState(definition, options, jars, reuse, credentials);
  const context: PrepareContext = { state, resources: await loadPluginResources(jars.plugin), artifactPath, logger };
  for (const server of Object.values(state.servers)) removeInstalledJars(server.dataDir);
  await definition.prepare(context);
  writeContainerIdentity(state);
  writeText(state.composeFile, definition.compose(context));
  saveState(state);
  const environment = new Environment(state, logger);
  const started = Date.now();
  logger.info(`starting ${definition.name}: ${Object.keys(state.servers).join(", ")}`);
  if (options.updateFixture) await new ReleaseMirror(state.project).publishFiles("base");
  const helpers = helperContainers(options).map(({ name }) => name);
  if (helpers.length > 0) await environment.composeUp(helpers);
  const steps = await bootSteps(definition, environment, options).catch((error: unknown) => {
    throw new Error(`${definition.name} did not come up: ${errorMessage(error)}\nInspect with "logs <server>" or "errors"; tear down with "down".`);
  });
  if (botGatewayVersion(options) !== null) await waitForBotGateway(containerName(options.topology, BOT_GATEWAY_SERVICE));
  if (runsVoiceRelay(options)) await waitForVoiceRelay(containerName(options.topology, VOICE_RELAY_SERVICE));
  state.bootedAt = new Date().toISOString();
  environment.save();
  return {
    topology: state.topology,
    project: state.project,
    entry: `127.0.0.1:${entryGamePort(state)}`,
    panel: state.instance.baseUrl,
    servers: Object.fromEntries(
      Object.values(state.servers).map((server) => [
        server.name,
        { container: server.container, gamePort: server.gamePort, rconPort: server.rconPort, httpPort: server.httpPort },
      ]),
    ),
    steps,
    totalSeconds: secondsSince(started),
    problems: await environment.problems({}, definition.expectedBootProblems),
  };
}

export interface Leftovers {
  containers: string[];
  networks: string[];
  volumes: string[];
  botDaemon: boolean;
  state: boolean;
  busyPorts: HostPort[];
}

function topologiesInScope(state: EnvironmentState | null): readonly TopologyName[] {
  if (HARNESS_LANE === null) return TOPOLOGY_NAMES;
  return state ? [state.topology] : [];
}

export async function leftovers(ports: readonly HostPort[] = [], scope: readonly TopologyName[] = topologiesInScope(readState())): Promise<Leftovers> {
  const resources = await Promise.all(scope.map(async (topology) => projectResources(projectName(topology))));
  const runContainers = await harnessRunContainers();
  return {
    containers: [...resources.flatMap((entry) => entry.containers), ...runContainers],
    networks: resources.flatMap((entry) => entry.networks),
    volumes: resources.flatMap((entry) => entry.volumes),
    botDaemon: await botDaemonRunning(),
    state: readState() !== null,
    busyPorts: await busyPorts(ports),
  };
}

export function isClean(found: Leftovers, options: { volumesKept: boolean }): boolean {
  const volumes = options.volumesKept ? 0 : found.volumes.length;
  return found.containers.length + found.networks.length + volumes + found.busyPorts.length === 0 && !found.botDaemon && !found.state;
}

export interface DownReport {
  topology: string | null;
  botDaemon: { wasRunning: boolean; stopped: boolean };
  stopped: StopReport[];
  archivedLogs: string | null;
  dataKept: boolean;
  leftovers: Leftovers;
  clean: boolean;
}

export async function down(options: { keepData: boolean }, logger: Logger): Promise<DownReport> {
  const state = readState();
  const botDaemon = await stopBotDaemon();
  let stopped: StopReport[] = [];
  let archivedLogs: string | null = null;
  if (state) {
    const environment = new Environment(state, logger);
    stopped = await environment.stopAll();
    archivedLogs = await environment.archiveLogs();
    forgetLogStreams(Object.values(state.servers).map((server) => server.container));
    if (existsSync(state.composeFile)) {
      const volumes = options.keepData ? [] : ["--volumes"];
      await compose(state.project, state.composeFile, ["down", ...volumes, "--remove-orphans", "--timeout", "30"], {
        allowFailure: true,
        timeoutMs: 180_000,
      });
    }
  }
  const scope = topologiesInScope(state);
  for (const topology of scope) await forceRemoveProject(projectName(topology), { keepVolumes: options.keepData });
  if (state && options.keepData) keepInstanceCredentials(state);
  clearState();
  removePath(MARKS_FILE);
  if (!options.keepData) removePath(RUNTIME_DIR);
  const ports = state ? publishedPorts(TOPOLOGIES[state.topology], state.options) : [];
  let found = await leftovers(ports, scope);
  for (let attempt = 0; attempt < 10 && found.busyPorts.length > 0; attempt += 1) {
    await sleep(1000);
    found = await leftovers(ports, scope);
  }
  return {
    topology: state?.topology ?? null,
    botDaemon,
    stopped,
    archivedLogs,
    dataKept: options.keepData,
    leftovers: found,
    clean: isClean(found, { volumesKept: options.keepData }),
  };
}

export interface StatusReport {
  up: boolean;
  topology?: string;
  entry?: string;
  panel?: string;
  claimed?: boolean | null;
  connectPending?: boolean;
  bootedAt?: string | null;
  servers?: Record<string, { container: string; status: string; exitCode: number | null; oomKilled: boolean; ports: Record<string, number | null> }>;
  leftovers?: Leftovers;
}

export async function status(logger: Logger): Promise<StatusReport> {
  const state = readState();
  if (!state) return { up: false, leftovers: await leftovers() };
  const environment = new Environment(state, logger);
  const servers = Object.fromEntries(
    await Promise.all(
      Object.values(state.servers).map(async (server) => {
        const container = await containerState(server.container);
        return [
          server.name,
          {
            container: server.container,
            status: container.status,
            exitCode: container.exitCode,
            oomKilled: container.oomKilled,
            ports: { game: server.gamePort, rcon: server.rconPort, http: server.httpPort },
          },
        ] as const;
      }),
    ),
  );
  const claimed = await environment.instance.isClaimed().catch(() => null);
  return {
    up: true,
    topology: state.topology,
    entry: `127.0.0.1:${entryGamePort(state)}`,
    panel: state.instance.baseUrl,
    claimed,
    connectPending: state.connectPending,
    bootedAt: state.bootedAt,
    servers,
  };
}
