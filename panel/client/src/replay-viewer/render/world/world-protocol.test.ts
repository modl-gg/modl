import test from 'node:test';
import assert from 'node:assert/strict';
import { parseWorldResponse } from './world-protocol.ts';

void test('a failed section is a non-fatal response of its own', () => {
  assert.deepEqual(parseWorldResponse({ type: 'section-failed', generation: 3, key: 42 }), { type: 'section-failed', generation: 3, key: 42 });
});

void test('a malformed failed section response is rejected', () => {
  assert.equal(parseWorldResponse({ type: 'section-failed', generation: 3 }), null);
  assert.equal(parseWorldResponse({ type: 'section-failed', generation: '3', key: 42 }), null);
  assert.equal(parseWorldResponse({ type: 'section-failed', generation: 3, key: Number.NaN }), null);
});

void test('worker errors stay fatal errors', () => {
  assert.deepEqual(parseWorldResponse({ type: 'error', message: 'atlas failed' }), { type: 'error', message: 'atlas failed' });
});
