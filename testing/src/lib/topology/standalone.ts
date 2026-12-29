import { lineOf } from "../server/lines";
import { slotPort, TOPOLOGY_BASE_PORTS } from "../docker/host-slot";
import { settings } from "../settings";
import { gameServerJar, requireServer } from "../environment/state";
import { paperService, renderCompose } from "./compose";
import { embeddedConnectionPatches, modlConfigPatches, serverFeaturesPatches } from "./modl-config";
import { installEmbeddedServer, writeConnection, writeModlConfig, writeServerFeatures } from "./server-files";
import type { BootContext, BootStep, PrepareContext, ServerSpec, TopologyDefinition } from "./types";
import { voiceServerArtifacts, voiceServerJars, writeVoiceServerConfig } from "../voice/hosts";
import type { UpOptions } from "../environment/state";

const PAPER = "paper";
const BASE_PORTS = TOPOLOGY_BASE_PORTS.standalone;
const VOICE_PORT = slotPort(BASE_PORTS.voice);

function paperSpec(options: UpOptions): ServerSpec {
  return {
    name: PAPER,
    kind: "paper",
    role: "standalone",
    service: PAPER,
    memory: settings().embeddedHost,
    ports: {
      game: slotPort(BASE_PORTS.game),
      rcon: slotPort(BASE_PORTS.rcon),
      http: slotPort(BASE_PORTS.panel),
      ...(options.voice === "none" ? {} : { voice: VOICE_PORT }),
    },
  };
}

export const standalone: TopologyDefinition = {
  name: "standalone",
  description: "the line's game server + PacketEvents + modl embedded: the panel runs inside the Minecraft server",
  panelPort: slotPort(BASE_PORTS.panel),
  roles: { entry: PAPER, core: PAPER, data: PAPER, notices: PAPER },
  servers: (options) => [paperSpec(options)],
  artifacts: (options) => [...lineOf(options).paper.artifacts("none", options.realClient), ...voiceServerArtifacts(options)],
  needsServerJar: () => false,
  expectedBootProblems: [],

  async prepare(context: PrepareContext): Promise<void> {
    const dir = requireServer(context.state, PAPER).dataDir;
    await lineOf(context.state.options).paper.install({
      dir,
      rconPassword: context.state.rconPassword,
      forwarding: { kind: "none" },
      motd: "modl standalone",
      modlJar: gameServerJar(context.state),
      realClient: context.state.options.realClient,
      extraJars: voiceServerJars(context.state.options),
    });
    writeVoiceServerConfig(dir, context.state.options, VOICE_PORT);
    await installEmbeddedServer(dir, context.state.options.updateFixture);
    writeConnection(dir, context.resources.connection, embeddedConnectionPatches(context.state.options.presetAdminEmail, context.state.instance.baseUrl));
    writeModlConfig(dir, context.resources.config, modlConfigPatches(PAPER, context.state.options.updateFixture));
    writeServerFeatures(dir, context.resources.serverFeatures, serverFeaturesPatches(PAPER));
  },

  compose(context: PrepareContext): string {
    return renderCompose(context.state, {
      [PAPER]: paperService({ state: context.state, spec: paperSpec(context.state.options), hostsPanel: true }),
    });
  },

  async boot(context: BootContext): Promise<BootStep[]> {
    const since = await context.mark(PAPER);
    await context.composeUp([PAPER]);
    const bootSeconds = await context.waitForMinecraft(PAPER, since, "core");
    const panelSeconds = await context.waitForPanel();
    const setupCode = await context.instance.latestSetupCode();
    return [
      { step: "paper booted with modl embedded", seconds: bootSeconds },
      { step: "panel healthy", seconds: panelSeconds, detail: { panel: context.instance.baseUrl, setupCodePrinted: setupCode !== null } },
    ];
  },

  connect: () => [],
};
