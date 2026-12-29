import { mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { harnessLabels } from "../docker/docker";
import { slotPort, TOPOLOGY_BASE_PORTS } from "../docker/host-slot";
import { PANEL_JAVA_VERSION } from "../server/java-runtime";
import { lineOf } from "../server/lines";
import { ConsolePatterns } from "../contract/contract";
import { REPO_ROOT, ROOT_COMPOSE_BUILD_FILE, ROOT_COMPOSE_FILE } from "../paths";
import { settings } from "../settings";
import { gameServerJar, requireServer, type EnvironmentState, type UpOptions } from "../environment/state";
import { writeText } from "../util";
import { backendJvmOptions, CONTAINER_DATA_DIR, javaService, paperService, renderCompose } from "./compose";
import { modlConfigPatches, remoteConnectionPatches, serverFeaturesPatches } from "./modl-config";
import { serverMemoryMegabytes } from "./cpu-budget";
import { ownerApiKey } from "./owner-api-key";
import { releaseMirrorEnvironment } from "./release-mirror";
import { patchConnection, writeConnection, writeModlConfig, writeServerFeatures } from "./server-files";
import type { BootContext, BootStep, PrepareContext, ServerSpec, TopologyDefinition } from "./types";
import { jarEntry } from "../server/paper";
import { voiceServerArtifacts, voiceServerJars, writeVoiceServerConfig } from "../voice/hosts";

const BACKEND = "backend";
const PAPER = "paper";
const BACKEND_SERVICE = "modl";
const REMOTE_URL = `http://${BACKEND_SERVICE}:8080`;
const BASE_PORTS = TOPOLOGY_BASE_PORTS.remote;
const PANEL_PORT = slotPort(BASE_PORTS.panel);
const VOICE_PORT = slotPort(BASE_PORTS.voice);
const IMAGE_SERVER_JAR = "/app/modl-server.jar";

function backendSpec(options: UpOptions): ServerSpec {
  return {
    name: BACKEND,
    kind: "backend",
    role: "backend",
    service: BACKEND_SERVICE,
    memory: null,
    ports: { http: PANEL_PORT },
    dataMount: options.remoteBackend === "compose" ? "docker-volume" : "host",
  };
}

function paperSpec(options: UpOptions): ServerSpec {
  return {
    name: PAPER,
    kind: "paper",
    role: "remote-paper",
    service: PAPER,
    memory: settings().remotePaper,
    ports: { game: slotPort(BASE_PORTS.game), rcon: slotPort(BASE_PORTS.rcon), ...(options.voice === "none" ? {} : { voice: VOICE_PORT }) },
  };
}

function overrideFile(state: EnvironmentState): string {
  return join(dirname(state.composeFile), "backend.override.yml");
}

function instanceEnvironment(state: EnvironmentState): Record<string, string> {
  return {
    MODL_SERVER_NAME: settings().serverName,
    ...releaseMirrorEnvironment(state.options.updateFixture),
    ...(state.options.presetAdminEmail ? { MODL_ADMIN_EMAIL: state.options.presetAdminEmail, MODL_PUBLIC_URL: state.instance.baseUrl } : {}),
  };
}

function jarBackendEnvironment(state: EnvironmentState): Record<string, string> {
  return { MODL_DATA_DIR: CONTAINER_DATA_DIR, MODL_PORT: "8080", MODL_BIND_ADDRESS: "0.0.0.0", ...instanceEnvironment(state) };
}

function fixtureJarVolume(state: EnvironmentState): string[] {
  if (!state.options.updateFixture || state.serverJar === null) return [];
  return ["    volumes:", `      - ${JSON.stringify(`${state.serverJar}:${IMAGE_SERVER_JAR}:ro`)}`];
}

function mappingLines(values: Record<string, string>): string[] {
  return Object.entries(values).map(([key, value]) => `      ${JSON.stringify(key)}: ${JSON.stringify(value)}`);
}

function backendLimits(state: EnvironmentState): string[] {
  const { cpus } = requireServer(state, BACKEND);
  const memoryLimit = `${String(serverMemoryMegabytes(backendSpec(state.options)))}m`;
  return [...(cpus === null ? [] : [`    cpus: ${String(cpus)}`]), `    mem_limit: ${memoryLimit}`, `    memswap_limit: ${memoryLimit}`];
}

export function renderBackendOverride(state: EnvironmentState): string {
  return [
    "services:",
    `  ${BACKEND_SERVICE}:`,
    `    container_name: ${requireServer(state, BACKEND).container}`,
    "    labels:",
    ...mappingLines(harnessLabels()),
    "    env_file: !reset []",
    "    ports: !override",
    `      - "127.0.0.1:${PANEL_PORT}:8080"`,
    '    restart: "no"',
    ...backendLimits(state),
    "    environment:",
    ...mappingLines({ ...instanceEnvironment(state), JAVA_TOOL_OPTIONS: `-Xmx${String(settings().backendHeapMb)}M` }),
    ...fixtureJarVolume(state),
    "",
  ].join("\n");
}

export const remote: TopologyDefinition = {
  name: "remote",
  description: "modl server hosted separately (server jar, or the repository compose stack) + the line's game server in mode: remote",
  panelPort: PANEL_PORT,
  roles: { entry: PAPER, core: PAPER, data: BACKEND, notices: BACKEND },
  servers: (options: UpOptions) => [backendSpec(options), paperSpec(options)],
  artifacts: (options: UpOptions) => [...lineOf(options).paper.artifacts("none", false), ...voiceServerArtifacts(options)],
  needsServerJar: (options: UpOptions) => options.remoteBackend === "jar",
  expectedBootProblems: [],

  async prepare(context: PrepareContext): Promise<void> {
    mkdirSync(requireServer(context.state, BACKEND).dataDir, { recursive: true });
    if (context.state.options.remoteBackend === "compose") writeText(overrideFile(context.state), renderBackendOverride(context.state));
    const dir = requireServer(context.state, PAPER).dataDir;
    await lineOf(context.state.options).paper.install({
      dir,
      rconPassword: context.state.rconPassword,
      forwarding: { kind: "none" },
      motd: "modl remote",
      modlJar: gameServerJar(context.state),
      realClient: false,
      extraJars: voiceServerJars(context.state.options),
    });
    writeVoiceServerConfig(dir, context.state.options, VOICE_PORT);
    writeConnection(dir, context.resources.connection, remoteConnectionPatches(REMOTE_URL, context.state.instance.apiKey ?? ""));
    writeModlConfig(dir, context.resources.config, modlConfigPatches(PAPER, context.state.options.updateFixture));
    writeServerFeatures(dir, context.resources.serverFeatures, serverFeaturesPatches(PAPER));
  },

  compose(context: PrepareContext): string {
    const paper = paperService({ state: context.state, spec: paperSpec(context.state.options), hostsPanel: false });
    if (context.state.options.remoteBackend === "compose") {
      return renderCompose(context.state, { [PAPER]: paper }, [{ path: [ROOT_COMPOSE_FILE, ROOT_COMPOSE_BUILD_FILE, overrideFile(context.state)], project_directory: REPO_ROOT }]);
    }
    const serverJar = context.state.serverJar;
    if (!serverJar) throw new Error("remote topology with the jar backend needs dist/modl-server-<version>.jar");
    const backend = javaService({
      state: context.state,
      spec: backendSpec(context.state.options),
      minimumJava: PANEL_JAVA_VERSION,
      entry: jarEntry(serverJar),
      jvmOptions: backendJvmOptions(settings().backendHeapMb),
      serverArgs: "",
      environment: jarBackendEnvironment(context.state),
      pterodactyl: false,
    });
    return renderCompose(context.state, { [BACKEND_SERVICE]: backend, [PAPER]: paper });
  },

  async boot(context: BootContext): Promise<BootStep[]> {
    const backendSince = await context.mark(BACKEND);
    await context.composeUp([BACKEND_SERVICE], { build: context.state.options.remoteBackend === "compose" });
    const panelSeconds = await context.waitForPanel();
    const listening = await context.log(BACKEND).find(ConsolePatterns.backendListening, backendSince);
    return [
      {
        step: `modl server (${context.state.options.remoteBackend}) healthy`,
        seconds: panelSeconds,
        detail: { panel: context.instance.baseUrl, listening: listening.map((line) => line.text) },
      },
    ];
  },

  async connect(context: BootContext): Promise<BootStep[]> {
    const owner = await ownerApiKey(context);
    patchConnection(requireServer(context.state, PAPER).dataDir, remoteConnectionPatches(REMOTE_URL, owner.apiKey));
    const paperSince = await context.mark(PAPER);
    await context.composeUp([PAPER]);
    const paperSeconds = await context.waitForMinecraft(PAPER, paperSince, "core");
    return [owner.step, { step: "paper booted with modl in remote mode", seconds: paperSeconds, detail: { remoteUrl: REMOTE_URL } }];
  },
};
