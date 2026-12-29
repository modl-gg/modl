import test from 'node:test';
import assert from 'node:assert/strict';
import { PlaybackClock } from './playback-clock.ts';

await test('a clock stands still until it starts and again after a pause', () => {
  const clock = new PlaybackClock(10_000);
  assert.equal(clock.running, false);
  assert.equal(clock.timeAt(5_000), 0);

  clock.start(5_000);
  assert.equal(clock.running, true);
  assert.equal(clock.timeAt(7_000), 2_000);

  clock.pause(7_500);
  assert.equal(clock.running, false);
  assert.equal(clock.timeAt(60_000), 2_500);

  clock.start(60_000);
  assert.equal(clock.timeAt(61_000), 3_500);
});

await test('a seek stays inside the clip and keeps a running clock running', () => {
  const clock = new PlaybackClock(10_000);
  clock.seek(-500, 0);
  assert.equal(clock.timeAt(0), 0);
  clock.seek(12_000, 0);
  assert.equal(clock.timeAt(0), 10_000);

  clock.seek(4_000, 0);
  clock.start(1_000);
  clock.seek(8_000, 2_000);
  assert.equal(clock.running, true);
  assert.equal(clock.timeAt(2_500), 8_500);
});

await test('a new speed counts only from the moment it is set', () => {
  const clock = new PlaybackClock(10_000);
  clock.start(0);
  clock.setRate(2, 1_000);
  assert.equal(clock.timeAt(1_000), 1_000);
  assert.equal(clock.timeAt(2_000), 3_000);
  clock.setRate(0.5, 2_000);
  assert.equal(clock.timeAt(4_000), 4_000);
});

await test('the time never passes the end of the clip', () => {
  const clock = new PlaybackClock(10_000);
  clock.start(0);
  assert.equal(clock.timeAt(25_000), 10_000);
  assert.equal(clock.timeAt(9_000), 9_000);
});

await test('starting at the end begins the clip again', () => {
  const clock = new PlaybackClock(10_000);
  clock.start(0);
  clock.pause(12_000);
  assert.equal(clock.timeAt(12_000), 10_000);
  clock.start(20_000);
  assert.equal(clock.timeAt(20_000), 0);
  assert.equal(clock.timeAt(21_000), 1_000);
});
