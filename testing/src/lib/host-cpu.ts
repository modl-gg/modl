import { execInContainer } from "./docker";

const STAT_SEPARATOR = "---modl-cgroup---";
const IDLE_FIELDS = [3, 4];
const SATURATED_SHARE = 0.75;

export interface CpuCounters {
  atMs: number;
  hostCpus: number;
  hostBusyTicks: number;
  hostTotalTicks: number;
  containerMicros: number | null;
  throttledMicros: number | null;
}

export interface CpuLoad {
  hostCpus: number;
  hostBusyCores: number;
  containerCores: number | null;
  otherCores: number | null;
  throttledShare: number | null;
}

export function hostCountersFrom(procStat: string): Pick<CpuCounters, "hostCpus" | "hostBusyTicks" | "hostTotalTicks"> {
  const lines = procStat.split("\n");
  const total = lines.find((line) => /^cpu\s/.test(line));
  if (total === undefined) throw new Error(`/proc/stat has no cpu line: ${procStat.slice(0, 200)}`);
  const ticks = total.trim().split(/\s+/).slice(1).map(Number);
  const totalTicks = ticks.reduce((sum, value) => sum + value, 0);
  const idleTicks = IDLE_FIELDS.reduce((sum, index) => sum + (ticks[index] ?? 0), 0);
  return { hostCpus: lines.filter((line) => /^cpu\d+\s/.test(line)).length, hostBusyTicks: totalTicks - idleTicks, hostTotalTicks: totalTicks };
}

function cgroupValue(cpuStat: string, key: string): number | null {
  const match = new RegExp(`^${key}\\s+(\\d+)$`, "m").exec(cpuStat);
  return match?.[1] === undefined ? null : Number(match[1]);
}

export function countersFrom(output: string, atMs: number): CpuCounters {
  const [procStat = "", cpuStat = ""] = output.split(STAT_SEPARATOR);
  return {
    atMs,
    ...hostCountersFrom(procStat),
    containerMicros: cgroupValue(cpuStat, "usage_usec"),
    throttledMicros: cgroupValue(cpuStat, "throttled_usec"),
  };
}

export async function readCpuCounters(container: string): Promise<CpuCounters> {
  const result = await execInContainer(container, ["/bin/sh", "-c", `cat /proc/stat; echo '${STAT_SEPARATOR}'; cat /sys/fs/cgroup/cpu.stat 2>/dev/null || true`]);
  return countersFrom(result.stdout, Date.now());
}

function delta(later: number | null, earlier: number | null): number | null {
  return later === null || earlier === null ? null : later - earlier;
}

export function cpuLoadBetween(earlier: CpuCounters, later: CpuCounters): CpuLoad {
  const totalTicks = later.hostTotalTicks - earlier.hostTotalTicks;
  const hostBusyCores = totalTicks <= 0 ? 0 : ((later.hostBusyTicks - earlier.hostBusyTicks) / totalTicks) * later.hostCpus;
  const wallMicros = (later.atMs - earlier.atMs) * 1000;
  const containerMicros = delta(later.containerMicros, earlier.containerMicros);
  const throttledMicros = delta(later.throttledMicros, earlier.throttledMicros);
  const containerCores = containerMicros === null || wallMicros <= 0 ? null : containerMicros / wallMicros;
  return {
    hostCpus: later.hostCpus,
    hostBusyCores: round(hostBusyCores),
    containerCores: containerCores === null ? null : round(containerCores),
    otherCores: containerCores === null ? null : round(Math.max(0, hostBusyCores - containerCores)),
    throttledShare: throttledMicros === null || wallMicros <= 0 ? null : round(throttledMicros / wallMicros),
  };
}

export function hostSaturated(load: CpuLoad): boolean {
  return load.hostBusyCores >= load.hostCpus * SATURATED_SHARE;
}

function round(value: number): number {
  return Math.round(value * 100) / 100;
}
