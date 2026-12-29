import test, { mock } from 'node:test';
import assert from 'node:assert/strict';

import { apiFetch, showsRateLimitToast } from './api-fetch.ts';
import { ApiHttpError, isFeedbackShown } from './http-error.ts';

const GENERIC_LIMIT = JSON.stringify({ status: 429, error: 'Too Many Requests', message: 'Rate limit exceeded', code: 'RATE_LIMITED' });
const FEATURE_LIMIT = JSON.stringify({ status: 429, error: 'Too Many Requests', message: 'Wait', code: 'SETUP_CODE_COOLDOWN' });

function answerWith429(body: string): void {
  mock.method(globalThis, 'fetch', async () => Promise.resolve(new Response(body, { status: 429, headers: { 'Retry-After': '6' } })));
}

async function rejectionOf(request: Promise<Response>): Promise<ApiHttpError> {
  try {
    await request;
  } catch (error) {
    assert.ok(error instanceof ApiHttpError);
    return error;
  }
  assert.fail('the request was expected to fail');
}

await test('the shared rate limit toast covers only generic limits of requests that leave the feedback to it', () => {
  assert.equal(showsRateLimitToast('toast', GENERIC_LIMIT), true);
  assert.equal(showsRateLimitToast('toast', 'Rate limit exceeded'), true);
  assert.equal(showsRateLimitToast('toast', FEATURE_LIMIT), false);
  assert.equal(showsRateLimitToast('caller', GENERIC_LIMIT), false);
});

await test('a rate limit the caller renders is not marked as already shown', async () => {
  answerWith429(GENERIC_LIMIT);
  try {
    const error = await rejectionOf(apiFetch('/v1/public/tickets', { method: 'POST', body: {}, rateLimitFeedback: 'caller' }));
    assert.equal(error.status, 429);
    assert.equal(error.retryAfterSeconds, 6);
    assert.equal(isFeedbackShown(error), false);
  } finally {
    mock.restoreAll();
  }
});

await test('a feature rate limit is left to the page even when the shared toast is on', async () => {
  answerWith429(FEATURE_LIMIT);
  try {
    const error = await rejectionOf(apiFetch('/v1/public/setup/claim', { method: 'POST', body: {} }));
    assert.equal(isFeedbackShown(error), false);
  } finally {
    mock.restoreAll();
  }
});
