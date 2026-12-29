import { settings } from "../settings";
import type { UpOptions } from "../environment/state";
import { BOT_GATEWAY_MEMORY_MB, BOT_GATEWAY_SERVICE, botGatewayVersion } from "./bot-gateway";
import { memoryMegabytes } from "./compose";
import { RELEASE_MIRROR_MEMORY_MB, RELEASE_MIRROR_SERVICE } from "./release-mirror";
import type { ServerSpec } from "./types";
import { runsVoiceRelay, VOICE_RELAY_MEMORY_MB, VOICE_RELAY_SERVICE } from "./voice-relay";

const UNCAPPED_SERVER_HEADROOM_MB = 512;
const MIN_CONTAINER_CPUS = 1;

export interface BudgetedContainer {
  name: string;
  memoryMb: number;
}

export function serverMemoryMegabytes(spec: ServerSpec): number {
  return spec.memory === null ? settings().backendHeapMb + UNCAPPED_SERVER_HEADROOM_MB : memoryMegabytes(spec.memory.limit);
}

export function helperContainers(options: UpOptions): BudgetedContainer[] {
  const gateway = botGatewayVersion(options) === null ? [] : [{ name: BOT_GATEWAY_SERVICE, memoryMb: BOT_GATEWAY_MEMORY_MB }];
  const mirror = options.updateFixture ? [{ name: RELEASE_MIRROR_SERVICE, memoryMb: RELEASE_MIRROR_MEMORY_MB }] : [];
  const relay = runsVoiceRelay(options) ? [{ name: VOICE_RELAY_SERVICE, memoryMb: VOICE_RELAY_MEMORY_MB }] : [];
  return [...gateway, ...mirror, ...relay];
}

export function budgetedContainers(specs: readonly ServerSpec[], options: UpOptions): BudgetedContainer[] {
  return [...specs.map((spec) => ({ name: spec.name, memoryMb: serverMemoryMegabytes(spec) })), ...helperContainers(options)];
}

export function containerCpus(containers: readonly BudgetedContainer[], budget: number | null): Map<string, number> {
  const shares = new Map<string, number>();
  if (budget === null) return shares;
  const total = containers.reduce((sum, container) => sum + container.memoryMb, 0);
  for (const container of containers) {
    const share = budget * container.memoryMb / total;
    shares.set(container.name, Math.max(MIN_CONTAINER_CPUS, Math.round(share * 10) / 10));
  }
  return shares;
}

export function activeProcessorCount(cpus: number): number {
  return Math.max(1, Math.ceil(cpus));
}
