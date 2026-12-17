import { readFileSync } from "node:fs";
import { runDocker } from "./docker";

const SECTION_SEPARATOR = "---modl-cpu---";
const IDLE_FIELDS = [3, 4];
const CONTENDED_SHARE = 0.5;
const LINUX_USER_HZ = 100;
const PROC_STAT_FIRST_FIELD_AFTER_NAME = 3;
const PROC_STAT_UTIME_FIELD = 14;
const PROC_STAT_STIME_FIELD = 15;
const EXEC_TIMEOUT_MS = 30_000;

export interface ScenarioProcesses {
  core: string;
  others: readonly string[];
  botPid: number | null;
}

export interface CpuCounters {
  atMs: number;
  hostCpus: number;
  hostBusyTicks: number;
  hostTotalTicks: number;
  ownMicros: number | null;
  throttledMicros: number | null;
}

export interface CpuLoad {
  hostCpus: number;
  hostBusyCores: number;
  ownCores: number | null;
  externalCores: number | null;
  throttledShare: number | null;
}

interface HostTicks {
  hostCpus: number;
  hostBusyTicks: number;
  hostTotalTicks: number;
}

export function hostTicksFrom(procStat: string): HostTicks {
  const lines = procStat.split("\n");
  const total = lines.find((line) => /^cpu\s/.test(line));
  if (total === undefined) throw new Error(`/proc/stat has no cpu line: ${procStat.slice(0, 200)}`);
  const ticks = total.trim().split(/\s+/).slice(1).map(Number);
  const totalTicks = ticks.reduce((sum, value) => sum + value, 0);
  const idleTicks = IDLE_FIELDS.reduce((sum, index) => sum + (ticks[index] ?? 0), 0);
  return { hostCpus: lines.filter((line) => /^cpu\d+\s/.test(line)).length, hostBusyTicks: totalTicks - idleTicks, hostTotalTicks: totalTicks };
}

export function cgroupValue(cpuStat: string, key: string): number | null {
  const match = new RegExp(`^${key}\\s+(\\d+)$`, "m").exec(cpuStat);
  return match?.[1] === undefined ? null : Number(match[1]);
}

export function processMicrosFrom(procPidStat: string): number | null {
  const nameEnd = procPidStat.lastIndexOf(")");
  if (nameEnd < 0) return null;
  const fields = procPidStat.slice(nameEnd + 2).trim().split(/\s+/);
  const utime = Number(fields[PROC_STAT_UTIME_FIELD - PROC_STAT_FIRST_FIELD_AFTER_NAME]);
  const stime = Number(fields[PROC_STAT_STIME_FIELD - PROC_STAT_FIRST_FIELD_AFTER_NAME]);
  return Number.isFinite(utime) && Number.isFinite(stime) ? ((utime + stime) * 1_000_000) / LINUX_USER_HZ : null;
}

function sumOrNull(values: readonly (number | null)[]): number | null {
  let total = 0;
  for (const value of values) {
    if (value === null) return null;
    total += value;
  }
  return total;
}

function localText(path: string): string | null {
  try {
    return readFileSync(path, "utf8");
  } catch {
    return null;
  }
}

async function containerCpuMicros(container: string): Promise<number | null> {
  const result = await runDocker(["exec", container, "cat", "/sys/fs/cgroup/cpu.stat"], { allowFailure: true, timeoutMs: EXEC_TIMEOUT_MS });
  return result.code === 0 ? cgroupValue(result.stdout, "usage_usec") : null;
}

function sameKernelProcessMicros(hostBootId: string, botPid: number | null): number | null {
  const localBootId = localText("/proc/sys/kernel/random/boot_id")?.trim();
  if (localBootId !== hostBootId) return 0;
  const harness = process.cpuUsage();
  const bot = botPid === null ? 0 : processMicrosFrom(localText(`/proc/${String(botPid)}/stat`) ?? "");
  return bot === null ? null : harness.user + harness.system + bot;
}

export async function readCpuCounters(processes: ScenarioProcesses): Promise<CpuCounters> {
  const core = await runDocker(["exec", processes.core, "/bin/sh", "-c",
    `cat /proc/stat; echo '${SECTION_SEPARATOR}'; cat /sys/fs/cgroup/cpu.stat 2>/dev/null; echo '${SECTION_SEPARATOR}'; cat /proc/sys/kernel/random/boot_id`],
  { timeoutMs: EXEC_TIMEOUT_MS });
  const atMs = Date.now();
  const [procStat = "", cpuStat = "", bootId = ""] = core.stdout.split(SECTION_SEPARATOR);
  const others = await Promise.all(processes.others.map(containerCpuMicros));
  const ownMicros = sumOrNull([cgroupValue(cpuStat, "usage_usec"), ...others, sameKernelProcessMicros(bootId.trim(), processes.botPid)]);
  return { atMs, ...hostTicksFrom(procStat), ownMicros, throttledMicros: cgroupValue(cpuStat, "throttled_usec") };
}

function delta(later: number | null, earlier: number | null): number | null {
  return later === null || earlier === null ? null : later - earlier;
}

export function cpuLoadBetween(earlier: CpuCounters, later: CpuCounters): CpuLoad {
  const totalTicks = later.hostTotalTicks - earlier.hostTotalTicks;
  const hostBusyCores = totalTicks <= 0 ? 0 : ((later.hostBusyTicks - earlier.hostBusyTicks) / totalTicks) * later.hostCpus;
  const wallMicros = (later.atMs - earlier.atMs) * 1000;
  const ownMicros = delta(later.ownMicros, earlier.ownMicros);
  const throttledMicros = delta(later.throttledMicros, earlier.throttledMicros);
  const ownCores = ownMicros === null || wallMicros <= 0 ? null : ownMicros / wallMicros;
  return {
    hostCpus: later.hostCpus,
    hostBusyCores: round(hostBusyCores),
    ownCores: ownCores === null ? null : round(ownCores),
    externalCores: ownCores === null ? null : round(Math.max(0, hostBusyCores - ownCores)),
    throttledShare: throttledMicros === null || wallMicros <= 0 ? null : round(throttledMicros / wallMicros),
  };
}

export function contendedFromOutside(load: CpuLoad): boolean {
  return load.externalCores !== null && load.externalCores >= load.hostCpus * CONTENDED_SHARE;
}

function round(value: number): number {
  return Math.round(value * 100) / 100;
}
