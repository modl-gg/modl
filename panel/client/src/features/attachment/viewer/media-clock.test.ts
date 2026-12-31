import test from 'node:test';
import assert from 'node:assert/strict';
import { playableDurationMs } from './media-clock.ts';

function reachableUntil(...ends: number[]) {
  return { length: ends.length, end: (index: number) => ends[index] ?? 0 };
}

await test('a file that states its length uses it', () => {
  assert.equal(playableDurationMs({ duration: 12.5, currentTime: 1, seekable: reachableUntil(3) }), 12_500);
});

await test('a recording without a length grows with what can be reached', () => {
  assert.equal(playableDurationMs({ duration: Number.POSITIVE_INFINITY, currentTime: 1, seekable: reachableUntil(3) }), 3000);
  assert.equal(playableDurationMs({ duration: Number.POSITIVE_INFINITY, currentTime: 4, seekable: reachableUntil(Number.POSITIVE_INFINITY) }), 4000);
  assert.equal(playableDurationMs({ duration: Number.NaN, currentTime: 0, seekable: reachableUntil() }), 0);
});
