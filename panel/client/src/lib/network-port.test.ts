import test from 'node:test';
import assert from 'node:assert/strict';
import { portOf } from './network-port.ts';

await test('a port is a whole number from 1 to 65535', () => {
  assert.equal(portOf('1'), 1);
  assert.equal(portOf(' 587 '), 587);
  assert.equal(portOf('65535'), 65_535);
});

await test('everything else is no port', () => {
  for (const text of ['0', '65536', '', '   ', 'smtp', '25.5', '-25', '1e3']) {
    assert.equal(portOf(text), null, text);
  }
});
