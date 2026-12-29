import { readFileSync } from "node:fs";
import { cpus } from "node:os";
import { runDocker } from "./docker";
import { runProcess } from "../process";

const SECTION_SEPARATOR = "---modl-cpu---";
const IDLE_FIELDS = [3, 4];
const CONTENDED_SHARE = 0.5;
const CONTENDED_SAMPLES_SHARE = 0.25;
const LINUX_USER_HZ = 100;
const PROC_STAT_FIRST_FIELD_AFTER_NAME = 3;
const PROC_STAT_UTIME_FIELD = 14;
const PROC_STAT_STIME_FIELD = 15;
const EXEC_TIMEOUT_MS = 30_000;
const PS_TIME = /^(?:(\d+)-)?(?:(\d+):)?(\d+):(\d+(?:\.\d+)?)$/;

export interface ScenarioProcesses {
  core: string;
  others: readonly string[];
  botPid: number | null;
}

export interface MachineCounters {
  cpus: number;
  busyMs: number;
  totalMs: number;
  ownMicros: number | null;
}

export interface MachineLoad {
  cpus: number;
  externalCores: number | null;
}

export interface CpuCounters {
  atMs: number;
  hostCpus: number;
  hostBusyTicks: number;
  hostTotalTicks: number;
  ownMicros: number | null;
  throttledMicros: number | null;
  machine: MachineCounters | null;
}

export interface CpuLoad {
  hostCpus: number;
  hostBusyCores: number;
  ownCores: number | null;
  externalCores: number | null;
  throttledShare: number | null;
  machine: MachineLoad | null;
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

export function psMicrosFrom(time: string): number | null {
  const match = PS_TIME.exec(time.trim());
  if (match === null) return null;
  const [, days = "0", hours = "0", minutes = "0", seconds = "0"] = match;
  return Math.round((((Number(days) * 24 + Number(hours)) * 60 + Number(minutes)) * 60 + Number(seconds)) * 1_000_000);
}

async function psProcessMicros(pid: number): Promise<number | null> {
  const result = await runProcess("ps", ["-o", "time=", "-p", String(pid)], { allowFailure: true, timeoutMs: EXEC_TIMEOUT_MS });
  return result.code === 0 ? psMicrosFrom(result.stdout) : null;
}

function harnessMicros(): number {
  const usage = process.cpuUsage();
  return usage.user + usage.system;
}

function machineTicks(): Omit<MachineCounters, "ownMicros"> {
  const times = cpus().map((cpu) => cpu.times);
  const busyMs = times.reduce((sum, time) => sum + time.user + time.nice + time.sys + time.irq, 0);
  return { cpus: times.length, busyMs, totalMs: times.reduce((sum, time) => sum + time.idle, busyMs) };
}

export async function readCpuCounters(processes: ScenarioProcesses): Promise<CpuCounters> {
  const core = await runDocker(["exec", processes.core, "/bin/sh", "-c",
    `cat /proc/stat; echo '${SECTION_SEPARATOR}'; cat /sys/fs/cgroup/cpu.stat 2>/dev/null; echo '${SECTION_SEPARATOR}'; cat /proc/sys/kernel/random/boot_id`],
  { timeoutMs: EXEC_TIMEOUT_MS });
  const atMs = Date.now();
  const machine = machineTicks();
  const harness = harnessMicros();
  const [procStat = "", cpuStat = "", bootId = ""] = core.stdout.split(SECTION_SEPARATOR);
  const others = await Promise.all(processes.others.map(containerCpuMicros));
  const containers = sumOrNull([cgroupValue(cpuStat, "usage_usec"), ...others]);
  const counters = { atMs, ...hostTicksFrom(procStat), throttledMicros: cgroupValue(cpuStat, "throttled_usec") };
  if (localText("/proc/sys/kernel/random/boot_id")?.trim() === bootId.trim()) {
    const botMicros = processes.botPid === null ? 0 : processMicrosFrom(localText(`/proc/${String(processes.botPid)}/stat`) ?? "");
    return { ...counters, ownMicros: sumOrNull([containers, harness, botMicros]), machine: null };
  }
  const botDaemonMicros = processes.botPid === null ? 0 : await psProcessMicros(processes.botPid);
  return { ...counters, ownMicros: containers, machine: { ...machine, ownMicros: sumOrNull([containers, harness, botDaemonMicros]) } };
}

function delta(later: number | null, earlier: number | null): number | null {
  return later === null || earlier === null ? null : later - earlier;
}

function machineLoadBetween(earlier: CpuCounters, later: CpuCounters): MachineLoad | null {
  if (earlier.machine === null || later.machine === null) return null;
  const totalMs = later.machine.totalMs - earlier.machine.totalMs;
  const wallMicros = (later.atMs - earlier.atMs) * 1000;
  const ownMicros = delta(later.machine.ownMicros, earlier.machine.ownMicros);
  const machineCpus = later.machine.cpus;
  if (ownMicros === null || totalMs <= 0 || wallMicros <= 0) return { cpus: machineCpus, externalCores: null };
  const busyCores = ((later.machine.busyMs - earlier.machine.busyMs) / totalMs) * machineCpus;
  return { cpus: machineCpus, externalCores: round(Math.max(0, busyCores - ownMicros / wallMicros)) };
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
    machine: machineLoadBetween(earlier, later),
  };
}

function outsideKeepsHalfBusy(externalCores: number | null, cpuCount: number): boolean {
  return externalCores !== null && externalCores >= cpuCount * CONTENDED_SHARE;
}

export function contendedFromOutside(load: CpuLoad): boolean {
  return outsideKeepsHalfBusy(load.externalCores, load.hostCpus)
    || (load.machine !== null && outsideKeepsHalfBusy(load.machine.externalCores, load.machine.cpus));
}

export function oftenContended(loads: readonly CpuLoad[]): boolean {
  return loads.length > 0 && loads.filter(contendedFromOutside).length >= Math.ceil(loads.length * CONTENDED_SAMPLES_SHARE);
}

function round(value: number): number {
  return Math.round(value * 100) / 100;
}
