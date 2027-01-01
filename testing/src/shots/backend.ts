import { createHash } from "node:crypto";
import { cpSync, existsSync, mkdirSync, readdirSync, statSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { AiStub } from "../lib/ai/ai-stub";
import { yamlText } from "../lib/server/config-files";
import { DataDirectories, Endpoints, SetupCodeFiles } from "../lib/contract/contract";
import { compose, containerLogs, containerState, harnessLabels, runDocker } from "../lib/docker/docker";
import { HttpStatus, jsonField, type HttpResult, type SessionCredentials } from "../lib/panel/http";
import { InstanceClient, InstanceError } from "../lib/panel/instance";
import { PANEL_JAVA_VERSION, temurinJdk } from "../lib/server/java-runtime";
import type { Logger } from "../lib/log";
import { ContainerLog } from "../lib/console/logs";
import { harnessHostPorts } from "../lib/docker/host-slot";
import { CHECKOUT_ID, CONTAINER_ASSETS_DIR, REPO_ROOT } from "../lib/paths";
import { nearestFreePort } from "../lib/docker/ports";
import { serverJarPath } from "../lib/product";
import { hostUser } from "../lib/settings";
import type { InstanceState } from "../lib/environment/state";
import { backendJvmOptions, identityMounts, writeIdentityFiles } from "../lib/topology/compose";
import { errorMessage, newestModification, readTextFile, removePath, sleep, stageAndRename, writeText } from "../lib/util";
import { panelPaths, REVIEW_DIR, SHOTS_RUNTIME, type PanelPaths } from "./paths";

const PROJECT = `modl-shots-${CHECKOUT_ID}`;
const SERVICE = "backend";
const MAIN_PANEL = "main";
const PREFERRED_PORT = 18130;
const CONTAINER_DATA = "/data";
const CLOCK_FILE = "offset";
const CLOCK_CACHE_SECONDS = 1;
const CLOCK_POLL_MS = 100;
const CLOCK_LIMIT_MS = 30_000;
const CLOCK_REQUEST_MS = 5000;
const SECOND_MS = 1000;
const HEALTH_TIMEOUT_MS = 180_000;
const BUILD_TIMEOUT_MS = 600_000;
const HEAP_MB = 1024;
const RATE_LIMIT_WINDOW_MS = 61_000;
const RATE_LIMIT_RETRIES = 3;
const RETRY_MARGIN_MS = 1000;
const NO_CREDENTIALS: SessionCredentials = { cookies: {}, sessionKey: null };
const PANEL_SOURCE = join(REPO_ROOT, "panel", "client", "src");

export const SHOTS_OWNER_EMAIL = "owner@modl.test";
export const SHOTS_SERVER_NAME = "Emberfall Network";

const CLOCK_DOCKERFILE = [
  `FROM ${temurinJdk(PANEL_JAVA_VERSION)}`,
  "RUN apt-get update && apt-get install -y --no-install-recommends faketime && rm -rf /var/lib/apt/lists/* \\",
  ' && ln -s "$(find /usr/lib -name libfaketime.so.1 | head -n 1)" /usr/local/lib/libfaketime.so.1',
  "",
].join("\n");

function clockImage(): string {
  return `modl-testing-clock:${createHash("sha256").update(CLOCK_DOCKERFILE).digest("hex").slice(0, 12)}`;
}

async function ensureClockImage(logger: Logger): Promise<string> {
  const image = clockImage();
  const present = await runDocker(["image", "inspect", image], { allowFailure: true });
  if (present.code === 0) return image;
  logger.info(`building ${image} (the JDK with libfaketime, once)`);
  await runDocker(["build", "-t", image, "-"], { input: CLOCK_DOCKERFILE, timeoutMs: BUILD_TIMEOUT_MS });
  return image;
}

function offsetText(offsetMs: number): string {
  const seconds = Math.round(offsetMs / 1000);
  return seconds >= 0 ? `+${String(seconds)}` : String(seconds);
}

const WARM_UP_LIMIT_MS = 90_000;
const WARM_REQUEST_MS = 150;
const NETWORK_RETRIES = 3;
const NETWORK_RETRY_DELAY_MS = 1000;

async function sendWithNetworkRetry(send: () => Promise<HttpResult>): Promise<HttpResult> {
  for (let attempt = 0; ; attempt += 1) {
    try {
      return await send();
    } catch (error) {
      if (attempt >= NETWORK_RETRIES || !(error instanceof TypeError)) throw error;
      await sleep(NETWORK_RETRY_DELAY_MS);
    }
  }
}

function loopbackUrl(port: number): string {
  return `http://127.0.0.1:${String(port)}`;
}

function retryAfterMs(result: HttpResult): number {
  const seconds = Number(jsonField(result.json, "retryAfterSeconds"));
  return Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : RATE_LIMIT_WINDOW_MS;
}

function projectOf(panel: string): string {
  return panel === MAIN_PANEL ? PROJECT : `${PROJECT}-${panel}`;
}

function containerOf(panel: string): string {
  return `${projectOf(panel)}-${SERVICE}`;
}

async function removeContainers(panel: string, options: { allowFailure: boolean }): Promise<void> {
  const file = panelPaths(panel).composeFile;
  if (!existsSync(file)) return;
  await AiStub.stop(projectOf(panel));
  await compose(projectOf(panel), file, ["down", "--volumes", "--timeout", "60"], { ...options, timeoutMs: 180_000 });
}

function startedPanels(): string[] {
  return existsSync(SHOTS_RUNTIME) ? readdirSync(SHOTS_RUNTIME) : [];
}

async function clearRuntime(): Promise<void> {
  const panels = [...new Set([MAIN_PANEL, ...startedPanels()])];
  const states = await Promise.all(panels.map(async (panel) => containerState(containerOf(panel))));
  const running = panels.filter((_, index) => states[index]?.status === "running").map(containerOf);
  if (running.length > 0) throw new Error(`a screenshot panel is already running (${running.join(", ")}); stop it with npm run shots:down`);
  await Promise.all(panels.map(async (panel) => removeContainers(panel, { allowFailure: true })));
  removePath(SHOTS_RUNTIME);
}

function reachesTheJar(file: string): boolean {
  return !/\.test\.tsx?$/.test(file);
}

interface PanelPlace {
  name: string;
  port: number;
  origin: string;
}

export type DataSource = { kind: "fresh" } | { kind: "snapshot"; dir: string };

export class ShotsBackend {
  readonly name: string;
  readonly project: string;
  readonly container: string;
  readonly port: number;
  readonly origin: string;
  readonly log: ContainerLog;
  private readonly paths: PanelPaths;
  private readonly logger: Logger;
  private client: InstanceClient | null = null;
  private offsetMs = 0;
  private credentials: SessionCredentials = NO_CREDENTIALS;
  private apiKey: string | null = null;

  private constructor(place: PanelPlace, logger: Logger) {
    this.name = place.name;
    this.project = projectOf(place.name);
    this.container = containerOf(place.name);
    this.port = place.port;
    this.origin = place.origin;
    this.log = new ContainerLog(SERVICE, this.container);
    this.paths = panelPaths(place.name);
    this.logger = logger;
  }

  static async open(logger: Logger, preferredPort: number | null = null): Promise<ShotsBackend> {
    await clearRuntime();
    const port = await nearestFreePort(preferredPort ?? PREFERRED_PORT, harnessHostPorts());
    return new ShotsBackend({ name: MAIN_PANEL, port, origin: loopbackUrl(port) }, logger);
  }

  static async removeAll(logger: Logger): Promise<void> {
    const panels = startedPanels();
    await Promise.all(panels.map(async (panel) => removeContainers(panel, { allowFailure: false })));
    removePath(SHOTS_RUNTIME);
    logger.info(panels.length === 0 ? "there is no screenshot panel" : `removed ${panels.map(containerOf).join(", ")}`);
  }

  async besides(names: readonly string[]): Promise<ShotsBackend[]> {
    const taken = new Set([...harnessHostPorts(), this.port]);
    const panels: ShotsBackend[] = [];
    for (const name of names) {
      const port = await nearestFreePort(this.port + 1, taken);
      taken.add(port);
      panels.push(new ShotsBackend({ name, port, origin: this.origin }, this.logger));
    }
    return panels;
  }

  get baseUrl(): string {
    return loopbackUrl(this.port);
  }

  get dataDir(): string {
    return this.paths.data;
  }

  async start(source: DataSource, virtualNow: number): Promise<void> {
    const image = await ensureClockImage(this.logger);
    const jar = serverJarPath();
    if (!existsSync(jar)) throw new Error(`${jar} is missing; run ./gradlew dist in the repository`);
    if (newestModification(PANEL_SOURCE, reachesTheJar) > statSync(jar).mtimeMs) throw new Error(`${jar} is older than the panel source; run ./gradlew dist so the screenshots show the current panel`);
    removePath(this.paths.data);
    if (source.kind === "snapshot") {
      cpSync(source.dir, this.paths.data, { recursive: true });
    } else {
      mkdirSync(this.paths.data, { recursive: true });
      this.useSession(NO_CREDENTIALS, null);
    }
    writeIdentityFiles(this.paths.identity);
    this.writeClock(virtualNow);
    writeText(this.paths.composeFile, this.composeFile(image, jar));
    this.client = null;
    await compose(this.project, this.paths.composeFile, ["up", "-d", "--force-recreate"], { timeoutMs: 180_000 });
    await this.instance().waitHealthy(HEALTH_TIMEOUT_MS);
  }

  async isRunning(): Promise<boolean> {
    return (await containerState(this.container)).status === "running";
  }

  async advanceClockTo(virtualNow: number): Promise<void> {
    if (virtualNow > this.virtualNow()) await this.setClock(virtualNow);
  }

  async setClock(virtualNow: number): Promise<void> {
    if (virtualNow < this.virtualNow()) throw new Error(`the screenshot clock only moves forward; ${new Date(virtualNow).toISOString()} is in its past`);
    this.writeClock(virtualNow);
    await this.awaitClock(virtualNow);
  }

  private async awaitClock(virtualNow: number): Promise<void> {
    const second = Math.floor(virtualNow / SECOND_MS) * SECOND_MS;
    const deadline = Date.now() + CLOCK_LIMIT_MS;
    for (let time = await this.backendTime(); time === null || time < second; time = await this.backendTime()) {
      if (Date.now() > deadline) throw new Error(`the backend did not reach ${new Date(virtualNow).toISOString()} within ${CLOCK_LIMIT_MS}ms`);
      await sleep(CLOCK_POLL_MS);
    }
  }

  private async backendTime(): Promise<number | null> {
    try {
      const response = await fetch(`${this.baseUrl}${Endpoints.health}`, { signal: AbortSignal.timeout(CLOCK_REQUEST_MS) });
      await response.arrayBuffer();
      const time = Date.parse(response.headers.get("date") ?? "");
      return Number.isNaN(time) ? null : time;
    } catch {
      return null;
    }
  }

  async skipRateLimitWindow(waitMs = RATE_LIMIT_WINDOW_MS): Promise<void> {
    await this.setClock(this.virtualNow() + waitMs + RETRY_MARGIN_MS);
  }

  async warmUp(paths: readonly string[]): Promise<void> {
    const deadline = Date.now() + WARM_UP_LIMIT_MS;
    while (Date.now() < deadline) {
      const started = Date.now();
      for (const path of paths) await this.request(async () => this.instance().api(path));
      if ((Date.now() - started) / paths.length < WARM_REQUEST_MS) return;
    }
  }

  async request(send: () => Promise<HttpResult>): Promise<HttpResult> {
    let result = await sendWithNetworkRetry(send);
    for (let attempt = 0; attempt < RATE_LIMIT_RETRIES && result.status === HttpStatus.tooManyRequests; attempt += 1) {
      await this.skipRateLimitWindow(retryAfterMs(result));
      result = await sendWithNetworkRetry(send);
    }
    return result;
  }

  async withRateLimitRetry<T>(run: () => Promise<T>): Promise<T> {
    for (let attempt = 0; ; attempt += 1) {
      try {
        return await run();
      } catch (error) {
        if (attempt >= RATE_LIMIT_RETRIES || !(error instanceof InstanceError) || error.result?.status !== HttpStatus.tooManyRequests) throw error;
        await this.skipRateLimitWindow(retryAfterMs(error.result));
      }
    }
  }

  async stop(): Promise<void> {
    await this.saveLog();
    await removeContainers(this.name, { allowFailure: true });
  }

  useSession(credentials: SessionCredentials, apiKey: string | null): void {
    this.credentials = credentials;
    this.apiKey = apiKey;
    this.client = null;
  }

  instance(): InstanceClient {
    this.client ??= new InstanceClient(
      this.instanceState(),
      this.log,
      {
        readFile: async (path) => Promise.resolve(readTextFile(join(this.paths.data, path))),
        setupCodeFile: () => SetupCodeFiles.standalone,
        dataDirectory: () => DataDirectories.standalone,
        restartForNewSetupCode: async () => this.restart(),
      },
      (updated) => {
        this.credentials = { cookies: updated.cookies, sessionKey: updated.sessionKey };
        this.apiKey = updated.apiKey;
      },
      this.logger,
    );
    return this.client;
  }

  private async saveLog(): Promise<void> {
    try {
      if (!(await containerState(this.container)).exists) return;
      writeText(join(REVIEW_DIR, this.name === MAIN_PANEL ? "backend.log" : `backend-${this.name}.log`), await containerLogs(this.container));
    } catch (error) {
      this.logger.warn(`the log of ${this.container} was not saved: ${errorMessage(error)}`);
    }
  }

  private instanceState(): InstanceState {
    return {
      baseUrl: this.baseUrl,
      noticeServer: SERVICE,
      ownerEmail: SHOTS_OWNER_EMAIL,
      presetAdmin: false,
      cookies: { ...this.credentials.cookies },
      sessionKey: this.credentials.sessionKey,
      apiKey: this.apiKey,
      lastLoginCodeAt: null,
    };
  }

  private async restart(): Promise<void> {
    await compose(this.project, this.paths.composeFile, ["restart", SERVICE], { timeoutMs: 180_000 });
    await this.instance().waitHealthy(HEALTH_TIMEOUT_MS);
  }

  private virtualNow(): number {
    return Date.now() + this.offsetMs;
  }

  private writeClock(virtualNow: number): void {
    this.offsetMs = virtualNow - Date.now();
    stageAndRename(join(this.paths.clock, CLOCK_FILE), (staged) => {
      writeText(staged, offsetText(this.offsetMs));
    });
  }

  private composeFile(image: string, jar: string): string {
    return yamlText({
      name: this.project,
      services: {
        [SERVICE]: {
          image,
          container_name: this.container,
          labels: harnessLabels(),
          user: hostUser(),
          working_dir: CONTAINER_DATA,
          entrypoint: ["/bin/sh", "/modl-testing/run.sh"],
          environment: {
            SERVER_JAR: `/server/${basename(jar)}`,
            JVM_OPTS: backendJvmOptions(HEAP_MB).join(" "),
            SERVER_ARGS: "",
            TZ: "UTC",
            LD_PRELOAD: "/usr/local/lib/libfaketime.so.1",
            FAKETIME_TIMESTAMP_FILE: `/clock/${CLOCK_FILE}`,
            FAKETIME_CACHE_DURATION: String(CLOCK_CACHE_SECONDS),
            FAKETIME_DONT_FAKE_MONOTONIC: "0",
            MODL_DATA_DIR: CONTAINER_DATA,
            MODL_PORT: "8080",
            MODL_BIND_ADDRESS: "0.0.0.0",
            MODL_SERVER_NAME: SHOTS_SERVER_NAME,
            MODL_UPDATE_CHECK: "false",
          },
          volumes: [
            `${this.paths.data}:${CONTAINER_DATA}`,
            `${CONTAINER_ASSETS_DIR}:/modl-testing:ro`,
            `${dirname(jar)}:/server:ro`,
            `${this.paths.clock}:/clock:ro`,
            ...identityMounts(this.paths.identity),
          ],
          ports: [`127.0.0.1:${String(this.port)}:8080`],
          stop_grace_period: "60s",
          restart: "no",
        },
      },
    });
  }
}
