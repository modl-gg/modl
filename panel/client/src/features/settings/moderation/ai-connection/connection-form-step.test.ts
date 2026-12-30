import test from 'node:test';
import assert from 'node:assert/strict';
import { runConnectionFormStep, type ConnectionFormEffects } from './connection-form-step.ts';

interface FormState {
  errorKey: string | null;
  draft: string | null;
}

function formWith(state: FormState): ConnectionFormEffects {
  return {
    clearError: () => { state.errorKey = null; },
    showFailure: (error) => { state.errorKey = error instanceof Error ? error.message : 'unknown'; },
    clearForm: () => { state.draft = null; },
  };
}

await test('a finished step clears the form and an earlier error', async () => {
  const state: FormState = { errorKey: 'saveFailed', draft: 'typed' };
  assert.equal(await runConnectionFormStep(async () => Promise.resolve(), formWith(state)), true);
  assert.deepEqual(state, { errorKey: null, draft: null });
});

await test('a refused step shows its error and keeps what was typed', async () => {
  const state: FormState = { errorKey: null, draft: 'typed' };
  assert.equal(await runConnectionFormStep(async () => Promise.reject(new Error('keyInvalid')), formWith(state)), false);
  assert.deepEqual(state, { errorKey: 'keyInvalid', draft: 'typed' });
});

await test('an earlier error is gone while the step runs', async () => {
  const state: FormState = { errorKey: 'saveFailed', draft: 'typed' };
  await runConnectionFormStep(async () => {
    assert.equal(state.errorKey, null);
    assert.equal(state.draft, 'typed');
    return Promise.resolve();
  }, formWith(state));
});
