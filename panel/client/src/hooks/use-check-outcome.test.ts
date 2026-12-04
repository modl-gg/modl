import test from 'node:test';
import assert from 'node:assert/strict';

import { ApiHttpError } from '../lib/http-error.ts';
import { checkPassed, failedCheckOutcome } from './use-check-outcome.ts';

const GENERIC_LIMIT_BODY = JSON.stringify({ code: 'RATE_LIMITED', message: 'Rate limit exceeded', retryAfterSeconds: 7 });

await test('a check refused by a rate limit that was already reported leaves no outcome to render', () => {
  const reported = new ApiHttpError(429, 'Too Many Requests', GENERIC_LIMIT_BODY, 7, true);

  const outcome = failedCheckOutcome<boolean>(reported);

  assert.equal(checkPassed<boolean>(outcome, (result) => result), null);
  assert.equal(outcome, null);
});

await test('a reported failure wrapped as a cause also leaves no outcome', () => {
  const reported = new ApiHttpError(429, 'Too Many Requests', GENERIC_LIMIT_BODY, 7, true);

  assert.equal(failedCheckOutcome<boolean>(new Error('request failed', { cause: reported })), null);
});

await test('failures the user has not been told about stay as error outcomes', () => {
  const unreported = [
    new ApiHttpError(429, 'Too Many Requests', JSON.stringify({ code: 'DATABASE_MOVE_RUNNING' }), 5),
    new ApiHttpError(500, 'Internal Server Error', ''),
    new Error('network down'),
  ];

  for (const error of unreported) {
    const outcome = failedCheckOutcome<boolean>(error);
    assert.equal(checkPassed<boolean>(outcome, (result) => result), false);
    assert.deepEqual(outcome, { kind: 'error', error });
  }
});
