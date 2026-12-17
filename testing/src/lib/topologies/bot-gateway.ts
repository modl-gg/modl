import { ARTIFACTS, artifactPath } from "../artifacts";
import { containerLogs, containerState, harnessLabels } from "../docker";
import { temurinJre } from "../java-runtime";
import { lineOf, type LineChoice } from "../lines";
import { hostUser } from "../settings";
import { sleep } from "../util";

export const BOT_GATEWAY_SERVICE = "bot-gateway";
export const BOT_GATEWAY_MEMORY_MB = 768;
const GATEWAY_HEAP_MB = 512;
const GATEWAY_JAVA = 25;
const GATEWAY_JAR = "/gateway/ViaProxy.jar";
const GATEWAY_WORK_DIR = "/tmp";
const GATEWAY_LISTENING = "Binding proxy server to ";
const GATEWAY_START_TIMEOUT_MS = 60_000;
const GATEWAY_POLL_MS = 500;
const GATEWAY_LOG_TAIL = 20;

export interface GatewayRoute {
  container: string;
  backendService: string;
  backendPort: number;
  listenPort: number;
  hostPort: number;
}

export function botGatewayVersion(options: LineChoice): string | null {
  return lineOf(options).paper.botGateway;
}

export function botGatewayService(route: GatewayRoute, backendVersion: string, cpus: number | undefined): Record<string, unknown> {
  return {
    image: temurinJre(GATEWAY_JAVA),
    container_name: route.container,
    labels: harnessLabels(),
    user: hostUser(),
    working_dir: GATEWAY_WORK_DIR,
    command: [
      "java", `-Xmx${String(GATEWAY_HEAP_MB)}M`, "-jar", GATEWAY_JAR, "cli",
      "--bind-address", `0.0.0.0:${String(route.listenPort)}`,
      "--backend-address", `${route.backendService}:${String(route.backendPort)}`,
      "--backend-version", JSON.stringify(backendVersion),
      "--auth-method", "NONE",
    ],
    volumes: [`${artifactPath(ARTIFACTS.viaProxy)}:${GATEWAY_JAR}:ro`],
    ports: [`127.0.0.1:${String(route.hostPort)}:${String(route.listenPort)}`],
    read_only: true,
    tmpfs: [`${GATEWAY_WORK_DIR}:size=64m,mode=1777`],
    mem_limit: `${String(BOT_GATEWAY_MEMORY_MB)}m`,
    memswap_limit: `${String(BOT_GATEWAY_MEMORY_MB)}m`,
    ...(cpus === undefined ? {} : { cpus }),
    cap_drop: ["ALL"],
    security_opt: ["no-new-privileges:true"],
    restart: "no",
  };
}

export async function waitForBotGateway(container: string): Promise<void> {
  const deadline = Date.now() + GATEWAY_START_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const logs = await containerLogs(container);
    if (logs.includes(GATEWAY_LISTENING)) return;
    const state = await containerState(container);
    if (state.status === "exited" || state.status === "dead") throw new Error(`the bot gateway exited before it listened:\n${logs.trimEnd().split("\n").slice(-GATEWAY_LOG_TAIL).join("\n")}`);
    await sleep(GATEWAY_POLL_MS);
  }
  throw new Error(`the bot gateway did not listen within ${String(GATEWAY_START_TIMEOUT_MS)}ms`);
}
