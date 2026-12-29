export interface SaveStep<Snapshot, Value> {
  readonly needed: (stored: Snapshot, value: Value) => boolean;
  readonly send: (stored: Snapshot, value: Value) => Promise<Snapshot>;
}

export interface SteppedSaveOptions<Snapshot, Value> {
  readonly steps: readonly SaveStep<Snapshot, Value>[];
  readonly confirmUnchanged: (stored: Snapshot, value: Value) => Promise<Snapshot>;
}

export type SteppedSave<Snapshot, Value> = (
  base: Snapshot,
  value: Value,
  onCommitted?: (saved: Snapshot) => void,
) => Promise<Snapshot>;

export function steppedSave<Snapshot extends object, Value>({
  steps,
  confirmUnchanged,
}: SteppedSaveOptions<Snapshot, Value>): SteppedSave<Snapshot, Value> {
  const committed = new WeakMap<Snapshot, Snapshot>();
  return async (base, value, onCommitted) => {
    let stored = committed.get(base) ?? base;
    let sent = false;
    for (const step of steps) {
      if (!step.needed(stored, value)) continue;
      stored = await step.send(stored, value);
      sent = true;
      committed.set(base, stored);
      onCommitted?.(stored);
    }
    return sent ? stored : confirmUnchanged(stored, value);
  };
}
