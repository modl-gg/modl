import assert from "node:assert/strict";
import test from "node:test";
import { ClockGate } from "./clock-gate";

interface Deferred {
  promise: Promise<void>;
  resolve(): void;
}

function deferred(): Deferred {
  let resolve: () => void = () => undefined;
  const promise = new Promise<void>((settle) => {
    resolve = settle;
  });
  return { promise, resolve: () => { resolve(); } };
}

async function settled(): Promise<void> {
  await new Promise((resolve) => setImmediate(resolve));
}

await test("a clock move waits for every running capture and holds new ones back", async () => {
  const events: string[] = [];
  const moved = deferred();
  const gate = new ClockGate(async () => {
    events.push("move");
    await moved.promise;
  });
  const [first, second] = [deferred(), deferred()];
  const running = [first, second].map(async (capture) => gate.capture(async () => capture.promise));
  const move = gate.move();
  const late = gate.capture(async () => {
    events.push("late capture");
    return Promise.resolve();
  });
  first.resolve();
  await settled();
  assert.deepEqual(events, []);
  second.resolve();
  await settled();
  assert.deepEqual(events, ["move"]);
  moved.resolve();
  await Promise.all([...running, move, late]);
  assert.deepEqual(events, ["move", "late capture"]);
});

await test("captures that ask for a move at the same time share one move", async () => {
  let moves = 0;
  const gate = new ClockGate(async () => {
    moves += 1;
    return Promise.resolve();
  });
  await Promise.all([gate.move(), gate.move(), gate.move()]);
  assert.equal(moves, 1);
  await gate.move();
  assert.equal(moves, 2);
});

await test("a failed capture releases the gate, and a failed move reaches the caller", async () => {
  const gate = new ClockGate(async () => Promise.reject(new Error("the clock is stuck")));
  await assert.rejects(gate.capture(async () => Promise.reject(new Error("no page"))), /no page/);
  await assert.rejects(gate.move(), /the clock is stuck/);
  assert.equal(await gate.capture(async () => Promise.resolve("taken")), "taken");
});
