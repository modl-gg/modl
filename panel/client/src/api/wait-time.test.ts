import test from 'node:test';
import assert from 'node:assert/strict';
import { waitTimeText } from './wait-time.ts';

await test('a wait below two minutes is given in seconds', () => {
  assert.equal(waitTimeText(1, 'en'), '1 second');
  assert.equal(waitTimeText(119, 'en'), '119 seconds');
});

await test('a wait from two minutes to below two hours is given in whole minutes, rounded up', () => {
  assert.equal(waitTimeText(120, 'en'), '2 minutes');
  assert.equal(waitTimeText(121, 'en'), '3 minutes');
  assert.equal(waitTimeText(7_199, 'en'), '120 minutes');
});

await test('a wait from two hours is given in whole hours, rounded up', () => {
  assert.equal(waitTimeText(7_200, 'en'), '2 hours');
  assert.equal(waitTimeText(7_201, 'en'), '3 hours');
});

await test('the wait follows the language', () => {
  assert.equal(waitTimeText(300, 'de'), '5 Minuten');
});
