import { currentSignal, uncancelled } from "../cancellation";
import { ProcessTimeoutError, runProcess, type CommandResult, type RunOptions } from "../process";
import type { HostPort } from "./ports";
import { errorMessage, randomSecret, sleep } from "../util";
import { CHECKOUT_ID, HARNESS_LANE, HARNESS_ROOT } from "../paths";

export const HARNESS_LABEL = "gg.modl.testing";
export const LANE_LABEL = "gg.modl.testing.lane";
const CHECKOUT_LABEL = "gg.modl.testing.checkout";
const CHECKOUT_PATH_LABEL = "gg.modl.testing.checkout.path";
const RUN_LABEL = "gg.modl.testing.run";
const LANE_VALUE = HARNESS_LANE ?? "interactive";
const ONE_SHOT_REMOVE_TIMEOUT_MS = 60_000;
const ONE_SHOT_OUTPUT_CHARS = 3000;

export function harnessLabels(): Record<string, string> {
  return { [HARNESS_LABEL]: "1", [CHECKOUT_LABEL]: CHECKOUT_ID, [CHECKOUT_PATH_LABEL]: HARNESS_ROOT, [LANE_LABEL]: LANE_VALUE };
}

function runLabelArguments(): string[] {
  return Object.entries({ ...harnessLabels(), [RUN_LABEL]: "1" }).flatMap(([key, value]) => ["--label", `${key}=${value}`]);
}

export async function runDocker(args: string[], options: RunOptions = {}): Promise<CommandResult> {
  return runProcess("docker", args, options);
}

export type DockerAvailability = { ok: true; serverVersion: string; composeVersion: string } | { ok: false; error: string };

export async function dockerAvailability(): Promise<DockerAvailability> {
  try {
    const server = await runDocker(["version", "--format", "{{.Server.Version}}"], { timeoutMs: 20_000 });
    const composePlugin = await runDocker(["compose", "version", "--short"], { timeoutMs: 20_000 });
    return { ok: true, serverVersion: server.stdout.trim(), composeVersion: composePlugin.stdout.trim() };
  } catch (error) {
    return { ok: false, error: errorMessage(error) };
  }
}

export interface DockerResources {
  cpus: number;
  memoryMb: number;
}

const BYTES_PER_MEGABYTE = 1024 * 1024;

export async function dockerResources(): Promise<DockerResources> {
  const info = await runDocker(["info", "--format", "{{.NCPU}} {{.MemTotal}}"], { timeoutMs: 20_000 });
  const [cpus = "", bytes = ""] = info.stdout.trim().split(/\s+/);
  const resources = { cpus: Number(cpus), memoryMb: Math.floor(Number(bytes) / BYTES_PER_MEGABYTE) };
  if (!Number.isInteger(resources.cpus) || resources.cpus < 1 || !Number.isFinite(resources.memoryMb) || resources.memoryMb < 1) {
    throw new Error(`docker info reported no usable CPU count and memory: '${info.stdout.trim()}'`);
  }
  return resources;
}

export async function runningMountSources(): Promise<string[] | null> {
  const running = await runDocker(["ps", "-q"], { allowFailure: true, timeoutMs: 20_000 });
  if (running.code !== 0) return null;
  const ids = running.stdout.split("\n").map((line) => line.trim()).filter((line) => line !== "");
  if (ids.length === 0) return [];
  const mounts = await runDocker(["inspect", "--format", "{{range .Mounts}}{{println .Source}}{{end}}", ...ids], { allowFailure: true, timeoutMs: 30_000 });
  if (mounts.code !== 0) return null;
  return mounts.stdout.split("\n").map((line) => line.trim()).filter((line) => line !== "");
}

export async function pullIfMissing(image: string, timeoutMs: number): Promise<void> {
  const present = await runDocker(["image", "inspect", image], { allowFailure: true });
  if (present.code !== 0) await runDocker(["pull", image], { timeoutMs });
}

export async function compose(project: string, file: string, args: string[], options?: RunOptions): Promise<CommandResult> {
  return runDocker(["compose", "-p", project, "-f", file, ...args], options);
}

export interface ContainerState {
  exists: boolean;
  status: string;
  exitCode: number | null;
  startedAt: string | null;
  oomKilled: boolean;
}

export async function containerState(container: string): Promise<ContainerState> {
  const result = await runDocker(
    ["inspect", "-f", "{{.State.Status}}|{{.State.ExitCode}}|{{.State.StartedAt}}|{{.State.OOMKilled}}", container],
    { allowFailure: true },
  );
  if (result.code !== 0) return { exists: false, status: "missing", exitCode: null, startedAt: null, oomKilled: false };
  const [status, exitCode, startedAt, oomKilled] = result.stdout.trim().split("|");
  return {
    exists: true,
    status: status ?? "unknown",
    exitCode: exitCode === undefined ? null : Number(exitCode),
    startedAt: startedAt ?? null,
    oomKilled: oomKilled === "true",
  };
}

export function containerExit(state: ContainerState): string | null {
  if (state.status !== "exited" && state.status !== "dead") return null;
  return `exited (code ${String(state.exitCode)}${state.oomKilled ? ", OOM killed" : ""})`;
}

export async function containerLogs(container: string, since?: string): Promise<string> {
  const args = ["logs", "--timestamps"];
  if (since) args.push("--since", since);
  args.push(container);
  const result = await runDocker(args, { timeoutMs: 60_000 });
  return `${result.stdout}${result.stderr}`;
}

export interface ListeningWait {
  container: string;
  line: string;
  what: string;
  timeoutMs: number;
}

const LISTENING_POLL_MS = 500;
const LISTENING_LOG_TAIL = 20;

export async function waitForListening(wait: ListeningWait): Promise<void> {
  const deadline = Date.now() + wait.timeoutMs;
  while (Date.now() < deadline) {
    const logs = await containerLogs(wait.container).catch(errorMessage);
    if (logs.includes(wait.line)) return;
    const state = await containerState(wait.container);
    if (state.status === "exited" || state.status === "dead") throw new Error(`${wait.what} exited before it listened:\n${logs.trimEnd().split("\n").slice(-LISTENING_LOG_TAIL).join("\n")}`);
    await sleep(LISTENING_POLL_MS);
  }
  throw new Error(`${wait.what} did not listen within ${String(wait.timeoutMs)}ms`);
}

export async function execInContainer(container: string, command: string[], options: RunOptions = {}): Promise<CommandResult> {
  return runDocker(["exec", container, ...command], { timeoutMs: 30_000, ...options });
}

export async function readContainerFile(container: string, path: string): Promise<string | null> {
  const result = await runDocker(["exec", container, "cat", path], { allowFailure: true, timeoutMs: 30_000 });
  return result.code === 0 ? result.stdout : null;
}

const CGROUP_MEMORY_STAT = "/sys/fs/cgroup/memory.stat";
const UNRECLAIMABLE_MEMORY = ["anon", "shmem"] as const;

export function unreclaimableMemoryMb(memoryStat: string): number | null {
  const bytes = new Map(memoryStat.split("\n").map((line) => {
    const [name = "", value = ""] = line.split(" ");
    return [name, Number.parseInt(value, 10)] as const;
  }));
  const used = UNRECLAIMABLE_MEMORY.reduce((sum, name) => sum + (bytes.get(name) ?? Number.NaN), 0);
  return Number.isNaN(used) ? null : Math.round(used / BYTES_PER_MEGABYTE);
}

export async function containerMemoryMb(container: string): Promise<number | null> {
  const memoryStat = await readContainerFile(container, CGROUP_MEMORY_STAT);
  return memoryStat === null ? null : unreclaimableMemoryMb(memoryStat);
}

export async function killContainer(container: string): Promise<CommandResult> {
  return runDocker(["kill", "--signal", "KILL", container], { allowFailure: true });
}

export async function startContainer(container: string): Promise<CommandResult> {
  return runDocker(["start", container]);
}

export async function stopContainer(container: string, timeoutSeconds: number): Promise<CommandResult> {
  return runDocker(["stop", "--time", String(timeoutSeconds), container], {
    allowFailure: true,
    timeoutMs: (timeoutSeconds + 30) * 1000,
  });
}

export interface ProjectResources {
  containers: string[];
  networks: string[];
  volumes: string[];
}

async function listByLabel(kind: "ps" | "network" | "volume", ...labels: string[]): Promise<string[]> {
  const filters = labels.flatMap((label) => ["--filter", `label=${label}`]);
  const args = kind === "ps" ? ["ps", "-a", ...filters, "--format", "{{.Names}}"] : [kind, "ls", ...filters, "--format", "{{.Name}}"];
  const result = await runDocker(args, { allowFailure: true });
  return result.stdout.split("\n").map((line) => line.trim()).filter(Boolean);
}

export async function runningProjectContainers(project: string): Promise<string[]> {
  const result = await runDocker(["ps", "--filter", `label=com.docker.compose.project=${project}`, "--format", "{{.Names}}"], { timeoutMs: 30_000 });
  return result.stdout.split("\n").map((line) => line.trim()).filter(Boolean);
}

export async function projectResources(project: string): Promise<ProjectResources> {
  const label = `com.docker.compose.project=${project}`;
  const [containers, networks, volumes] = await Promise.all([
    listByLabel("ps", label),
    listByLabel("network", label),
    listByLabel("volume", label),
  ]);
  return { containers, networks, volumes };
}

export async function harnessRunContainers(): Promise<string[]> {
  return listByLabel("ps", RUN_LABEL, `${CHECKOUT_LABEL}=${CHECKOUT_ID}`, `${LANE_LABEL}=${LANE_VALUE}`);
}

export type PortHolderOrigin =
  | { kind: "foreign" }
  | { kind: "harness-before-checkout-ids"; project: string }
  | { kind: "checkout"; path: string; lane: string };

export interface PortHolder {
  port: HostPort;
  container: string;
  project: string;
  origin: PortHolderOrigin;
}

function portHolderOrigin(harness: string, checkout: string, lane: string, project: string): PortHolderOrigin {
  if (checkout !== "") return { kind: "checkout", path: checkout, lane: lane === "" ? LANE_VALUE : lane };
  if (harness !== "") return { kind: "harness-before-checkout-ids", project };
  return { kind: "foreign" };
}

export async function portHolders(ports: readonly HostPort[]): Promise<PortHolder[]> {
  const labels = [HARNESS_LABEL, CHECKOUT_PATH_LABEL, LANE_LABEL, "com.docker.compose.project"];
  const format = ["{{.Names}}", ...labels.map((label) => `{{.Label "${label}"}}`)].join("\t");
  const holders = await Promise.all(ports.map(async (port) => {
    const result = await runDocker(["ps", "--filter", `publish=${String(port.port)}/${port.protocol}`, "--format", format], { allowFailure: true });
    return result.stdout.split("\n").filter((line) => line.trim() !== "").map((line): PortHolder => {
      const [container = "", harness = "", checkout = "", lane = "", project = ""] = line.split("\t").map((field) => field.trim());
      return { port, container, project, origin: portHolderOrigin(harness, checkout, lane, project) };
    });
  }));
  return holders.flat();
}

async function projectContainers(project: string): Promise<string[]> {
  const result = await runDocker(["ps", "-a", "--filter", `label=com.docker.compose.project=${project}`, "--format", "{{.Names}}"], { timeoutMs: 30_000 });
  return result.stdout.split("\n").map((line) => line.trim()).filter(Boolean);
}

export async function removeProjectContainers(project: string): Promise<void> {
  const containers = await projectContainers(project);
  if (containers.length === 0) return;
  await runDocker(["rm", "-f", "-v", ...containers], { allowFailure: true });
  const left = await projectContainers(project);
  if (left.length > 0) throw new Error(`Docker did not remove these containers of ${project}: ${left.join(", ")}`);
}

export async function forceRemoveProject(project: string, options: { keepVolumes: boolean }): Promise<void> {
  const resources = await projectResources(project);
  if (resources.containers.length > 0) await runDocker(["rm", "-f", "-v", ...resources.containers], { allowFailure: true });
  const runContainers = await harnessRunContainers();
  if (runContainers.length > 0) await runDocker(["rm", "-f", ...runContainers], { allowFailure: true });
  for (const network of resources.networks) await runDocker(["network", "rm", network], { allowFailure: true });
  if (!options.keepVolumes) {
    for (const volume of resources.volumes) await runDocker(["volume", "rm", "-f", volume], { allowFailure: true });
  }
}

export interface OneShotRun {
  image: string;
  user: string;
  workdir: string;
  volumes: string[];
  environment?: Record<string, string>;
  command: string[];
  timeoutMs: number;
  allowFailure?: boolean;
  processesOf?: string;
  networkAdminOf?: string;
  network?: string;
  sysctls?: readonly string[];
  onOutput?: () => void;
}

export async function runOneShot(run: OneShotRun): Promise<CommandResult> {
  const name = `modl-oneshot-${CHECKOUT_ID}-${LANE_VALUE}-${randomSecret(6)}`;
  const args = ["run", "--rm", "--name", name, ...runLabelArguments(), "--user", run.user, "-w", run.workdir];
  if (run.processesOf !== undefined) args.push("--pid", `container:${run.processesOf}`);
  if (run.networkAdminOf !== undefined) args.push("--network", `container:${run.networkAdminOf}`, "--cap-add", "NET_ADMIN");
  if (run.network !== undefined) args.push("--network", run.network);
  for (const sysctl of run.sysctls ?? []) args.push("--sysctl", sysctl);
  for (const volume of run.volumes) args.push("-v", volume);
  for (const [key, value] of Object.entries(run.environment ?? {})) args.push("-e", `${key}=${value}`);
  args.push(run.image, ...run.command);
  try {
    const result = await runDocker(args, {
      timeoutMs: run.timeoutMs,
      allowFailure: run.allowFailure ?? false,
      ...(run.onOutput === undefined ? {} : { onOutput: run.onOutput }),
    });
    if (result.timedOut) {
      const output = (result.stderr || result.stdout).trim().slice(-ONE_SHOT_OUTPUT_CHARS);
      throw new ProcessTimeoutError(`${run.image} did not end within ${String(run.timeoutMs)} ms: ${output}`);
    }
    return result;
  } catch (error) {
    if (error instanceof ProcessTimeoutError || currentSignal()?.aborted === true) {
      await uncancelled(async () => runDocker(["rm", "-f", name], { allowFailure: true, timeoutMs: ONE_SHOT_REMOVE_TIMEOUT_MS }));
    }
    throw error;
  }
}

export interface Sidecar {
  name: string;
  image: string;
  network: string;
  alias: string;
  user: string;
  volumes: string[];
  environment: Record<string, string>;
  command: string[];
  tmpfs?: readonly string[];
  memory?: string;
}

export async function startSidecar(sidecar: Sidecar): Promise<void> {
  await removeSidecar(sidecar.name);
  const args = ["run", "-d", "--rm", "--name", sidecar.name, ...runLabelArguments(), "--user", sidecar.user];
  args.push("--network", sidecar.network, "--network-alias", sidecar.alias, "--read-only", "--cap-drop", "ALL");
  for (const volume of sidecar.volumes) args.push("-v", volume);
  for (const mount of sidecar.tmpfs ?? []) args.push("--tmpfs", mount);
  if (sidecar.memory !== undefined) args.push("--memory", sidecar.memory, "--memory-swap", sidecar.memory);
  for (const [key, value] of Object.entries(sidecar.environment)) args.push("-e", `${key}=${value}`);
  args.push(sidecar.image, ...sidecar.command);
  await runDocker(args, { timeoutMs: 180_000 });
}

export async function removeSidecar(name: string): Promise<void> {
  await runDocker(["rm", "-f", name], { allowFailure: true });
}
