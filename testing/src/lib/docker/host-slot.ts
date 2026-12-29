export const HARNESS_SLOTS = 8;
const PORT_STRIDE = 1000;

export const TOPOLOGY_BASE_PORTS = {
  standalone: { game: 25700, rcon: 25750, panel: 18123, voice: 25760 },
  network: { game: 25701, panel: 18124, lobbyRcon: 25751, survivalRcon: 25752, voice: 25761 },
  remote: { game: 25702, rcon: 25753, panel: 18125, voice: 25762 },
} as const satisfies Record<string, Record<string, number>>;

function slotFromEnvironment(): number {
  const text = process.env["MODL_TEST_SLOT"] ?? "";
  if (text === "") return 0;
  const slot = Number(text);
  if (!Number.isInteger(slot) || slot < 0 || slot >= HARNESS_SLOTS) throw new Error(`MODL_TEST_SLOT must be a whole number from 0 to ${String(HARNESS_SLOTS - 1)}`);
  return slot;
}

export const HARNESS_SLOT = slotFromEnvironment();

function portInSlot(base: number, slot: number): number {
  return base + slot * PORT_STRIDE;
}

export function slotPort(base: number): number {
  return portInSlot(base, HARNESS_SLOT);
}

export function harnessHostPorts(): ReadonlySet<number> {
  const bases = Object.values(TOPOLOGY_BASE_PORTS).flatMap((ports) => Object.values(ports));
  return new Set(bases.flatMap((base) => Array.from({ length: HARNESS_SLOTS }, (_, slot) => portInSlot(base, slot))));
}

export function subnetOctetInSlot(base: number, slot: number): number {
  return base + slot;
}
