import { settings } from "../settings";
import { memoryMegabytes } from "./compose";
import type { ServerSpec } from "./types";

const UNCAPPED_SERVER_HEADROOM_MB = 512;
const MIN_CONTAINER_CPUS = 1;

export function serverMemoryMegabytes(spec: ServerSpec): number {
  return spec.memory === null ? settings().backendHeapMb + UNCAPPED_SERVER_HEADROOM_MB : memoryMegabytes(spec.memory.limit);
}

export function containerCpus(specs: readonly ServerSpec[], budget: number | null): Map<string, number> {
  const shares = new Map<string, number>();
  if (budget === null) return shares;
  const total = specs.reduce((sum, spec) => sum + serverMemoryMegabytes(spec), 0);
  for (const spec of specs) {
    const share = budget * serverMemoryMegabytes(spec) / total;
    shares.set(spec.name, Math.max(MIN_CONTAINER_CPUS, Math.round(share * 10) / 10));
  }
  return shares;
}

export function activeProcessorCount(cpus: number): number {
  return Math.max(1, Math.ceil(cpus));
}
