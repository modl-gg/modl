import test from 'node:test';
import assert from 'node:assert/strict';
import { runConnectionFormStep, type ConnectionFormEffects } from './connection-form-step.ts';

interface FormState {
  errorKey: string | null;
  draft: string | null;
}

function formWith(state: FormState): ConnectionFormEffects {
  return {
    showError: (messageKey) => { state.errorKey = messageKey; },
    clearForm: () => { state.draft = null; },
  };
}

function messageKeyOf(error: unknown): string {
  return error instanceof Error ? error.message : 'unknown';
}

await test('a finished step clears the form and an earlier error', async () => {
  const state: FormState = { errorKey: 'saveFailed', draft: 'typed' };
  assert.equal(await runConnectionFormStep(async () => Promise.resolve(), messageKeyOf, formWith(state)), true);
  assert.deepEqual(state, { errorKey: null, draft: null });
});

await test('a refused step shows its error and keeps what was typed', async () => {
  const state: FormState = { errorKey: null, draft: 'typed' };
  assert.equal(await runConnectionFormStep(async () => Promise.reject(new Error('keyInvalid')), messageKeyOf, formWith(state)), false);
  assert.deepEqual(state, { errorKey: 'keyInvalid', draft: 'typed' });
});

await test('an earlier error is gone while the step runs', async () => {
  const state: FormState = { errorKey: 'saveFailed', draft: 'typed' };
  await runConnectionFormStep(async () => {
    assert.equal(state.errorKey, null);
    assert.equal(state.draft, 'typed');
    return Promise.resolve();
  }, messageKeyOf, formWith(state));
});
