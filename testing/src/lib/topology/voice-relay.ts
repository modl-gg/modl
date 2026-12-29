import { harnessLabels, waitForListening } from "../docker/docker";
import { CONTAINER_ASSETS_DIR } from "../paths";
import { tcpPorts, udpPorts, type HostPort } from "../docker/ports";
import { hostUser } from "../settings";
import type { UpOptions } from "../environment/state";

export const VOICE_RELAY_SERVICE = "voice-relay";
export const VOICE_RELAY_MEMORY_MB = 128;
const RELAY_IMAGE = "node:24-alpine";
const ASSETS_MOUNT = "/modl-testing";
const RELAY_LISTENING = "voice-relay listening";
const RELAY_START_TIMEOUT_MS = 60_000;

export interface VoiceRelayRoute {
  container: string;
  targetHost: string;
  port: number;
}

export function runsVoiceRelay(options: Pick<UpOptions, "voice">): boolean {
  return options.voice !== "none";
}

export function voiceHostPorts(port: number | undefined): HostPort[] {
  return [...udpPorts([port]), ...tcpPorts([port])];
}

export function voiceRelayService(route: VoiceRelayRoute, cpus: number | undefined): Record<string, unknown> {
  return {
    image: RELAY_IMAGE,
    container_name: route.container,
    labels: harnessLabels(),
    user: hostUser(),
    command: ["node", `${ASSETS_MOUNT}/voice-relay.mjs`],
    environment: { VOICE_RELAY_PORT: String(route.port), VOICE_RELAY_TARGET: route.targetHost },
    volumes: [`${CONTAINER_ASSETS_DIR}:${ASSETS_MOUNT}:ro`],
    ports: [`127.0.0.1:${String(route.port)}:${String(route.port)}/tcp`],
    read_only: true,
    mem_limit: `${String(VOICE_RELAY_MEMORY_MB)}m`,
    memswap_limit: `${String(VOICE_RELAY_MEMORY_MB)}m`,
    ...(cpus === undefined ? {} : { cpus }),
    cap_drop: ["ALL"],
    security_opt: ["no-new-privileges:true"],
    restart: "no",
  };
}

export async function waitForVoiceRelay(container: string): Promise<void> {
  await waitForListening({ container, line: RELAY_LISTENING, what: "the voice relay", timeoutMs: RELAY_START_TIMEOUT_MS });
}
