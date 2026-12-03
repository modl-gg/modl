export interface SlotSelection<T> {
  readonly accepted: readonly T[];
  readonly dropped: number;
}

export function freeUploadSlots(maxFiles: number, attachedCount: number, inFlight: number): number {
  return Math.max(0, maxFiles - attachedCount - inFlight);
}

export function withinSlots<T>(files: readonly T[], freeSlots: number): SlotSelection<T> {
  const accepted = files.slice(0, Math.max(0, freeSlots));
  return { accepted, dropped: files.length - accepted.length };
}
