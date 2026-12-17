export const HARNESS_SLOTS = 8;
const PORT_STRIDE = 1000;

function slotFromEnvironment(): number {
  const text = process.env["MODL_TEST_SLOT"] ?? "";
  if (text === "") return 0;
  const slot = Number(text);
  if (!Number.isInteger(slot) || slot < 0 || slot >= HARNESS_SLOTS) throw new Error(`MODL_TEST_SLOT must be a whole number from 0 to ${String(HARNESS_SLOTS - 1)}`);
  return slot;
}

export const HARNESS_SLOT = slotFromEnvironment();

export function slotPort(base: number): number {
  return base + HARNESS_SLOT * PORT_STRIDE;
}

export function slotSubnetOctet(base: number): number {
  return base + HARNESS_SLOT;
}
