import { dockerResources, type DockerResources } from "../lib/docker/docker";
import { HARNESS_SLOT, HARNESS_SLOTS } from "../lib/docker/host-slot";
import { errorMessage } from "../lib/util";
import type { Capacity } from "./schedule";

const MAX_LANES = 5;
const CPUS_PER_LANE = 2;
const DOCKER_RESERVED_MB = 1024;

export interface CapacityRequest {
  lanes: number | null;
  memoryMb: number | null;
}

export type CapacityEstimate = { known: true; capacity: Capacity } | { known: false; lanes: number | null; reason: string };

function requireSlots(lanes: number): number {
  const slotsLeft = HARNESS_SLOTS - HARNESS_SLOT;
  if (lanes > slotsLeft) throw new Error(`--lanes ${String(lanes)} needs ${String(lanes)} port slots from slot ${String(HARNESS_SLOT)}, but only ${String(slotsLeft)} exist`);
  return lanes;
}

function memoryBudget(memoryMb: number): number {
  return memoryMb - DOCKER_RESERVED_MB;
}

function capacityFrom(request: CapacityRequest, resources: DockerResources): Capacity {
  const lanes = request.lanes ?? Math.min(MAX_LANES, Math.max(1, Math.floor(resources.cpus / CPUS_PER_LANE)));
  return { lanes: requireSlots(lanes), memoryBudgetMb: memoryBudget(request.memoryMb ?? resources.memoryMb), cpus: resources.cpus };
}

export async function matrixCapacity(request: CapacityRequest): Promise<Capacity> {
  if (request.lanes !== null && request.memoryMb !== null) {
    return { lanes: requireSlots(request.lanes), memoryBudgetMb: memoryBudget(request.memoryMb), cpus: request.lanes * CPUS_PER_LANE };
  }
  return capacityFrom(request, await dockerResources());
}

export async function estimatedCapacity(request: CapacityRequest): Promise<CapacityEstimate> {
  if (request.lanes !== null) requireSlots(request.lanes);
  try {
    return { known: true, capacity: await matrixCapacity(request) };
  } catch (error) {
    return { known: false, lanes: request.lanes, reason: `Docker is not reachable (${errorMessage(error)}); pass --lanes and --memory to plan without it` };
  }
}
