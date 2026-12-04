import test from 'node:test';
import assert from 'node:assert/strict';

import { ApiHttpError } from '../../../../lib/http-error.ts';
import { UNKNOWN_ERROR_KEY, importFailureKey } from './import-failure.ts';

const GENERIC_LIMIT_BODY = JSON.stringify({ code: 'RATE_LIMITED', message: 'Rate limit exceeded', retryAfterSeconds: 53 });

await test('an import request refused by a rate limit that was already reported leaves no notice', () => {
  const reported = new ApiHttpError(429, 'Too Many Requests', GENERIC_LIMIT_BODY, 53, true);

  assert.equal(importFailureKey(reported), null);
  assert.equal(importFailureKey(new Error('request failed', { cause: reported })), null);
});

await test('no failure leaves no notice', () => {
  assert.equal(importFailureKey(null), null);
});

await test('import failures with a code show their own message', () => {
  const wrongState = new ApiHttpError(409, 'Conflict', JSON.stringify({ code: 'IMPORT_WRONG_STATE' }));

  assert.equal(importFailureKey(wrongState), 'pages.setup.import.errors.wrongState');
});

await test('failures the owner has not been told about fall back to the unknown message', () => {
  const unreported = [
    new ApiHttpError(429, 'Too Many Requests', GENERIC_LIMIT_BODY, 53),
    new ApiHttpError(500, 'Internal Server Error', ''),
    new Error('network down'),
  ];

  for (const error of unreported) {
    assert.equal(importFailureKey(error), UNKNOWN_ERROR_KEY);
  }
});
