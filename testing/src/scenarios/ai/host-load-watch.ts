import { cpuLoadBetween, oftenContended, readCpuCounters, type CpuCounters, type CpuLoad, type ScenarioProcesses } from "../../lib/docker/host-cpu";
import { sleep } from "../../lib/util";

const SAMPLE_EVERY_MS = 5000;
const RECENT_MS = 60_000;

export interface TimedLoad {
  atMs: number;
  load: CpuLoad;
}

export function contendedBefore(samples: readonly TimedLoad[], atMs: number): boolean {
  return oftenContended(samples.filter((sample) => sample.atMs > atMs - RECENT_MS && sample.atMs <= atMs + SAMPLE_EVERY_MS).map((sample) => sample.load));
}

export class HostLoadWatch {
  private readonly processes: ScenarioProcesses;
  private readonly samples: TimedLoad[] = [];
  private readonly sampling: Promise<void>;
  private last: CpuCounters;
  private stopped = false;

  private constructor(processes: ScenarioProcesses, first: CpuCounters) {
    this.processes = processes;
    this.last = first;
    this.sampling = this.sampleUntilStopped();
  }

  static async start(processes: ScenarioProcesses): Promise<HostLoadWatch> {
    return new HostLoadWatch(processes, await readCpuCounters(processes));
  }

  async stop(): Promise<readonly TimedLoad[]> {
    this.stopped = true;
    await this.sampling;
    return this.samples;
  }

  private async sampleUntilStopped(): Promise<void> {
    while (!this.stopped) {
      await sleep(SAMPLE_EVERY_MS);
      const counters = await readCpuCounters(this.processes).catch(() => null);
      if (counters === null) continue;
      this.samples.push({ atMs: counters.atMs, load: cpuLoadBetween(this.last, counters) });
      this.last = counters;
    }
  }
}
