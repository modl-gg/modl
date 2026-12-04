import test from 'node:test';
import assert from 'node:assert/strict';
import { failedLoad, isSettingsLoadReady, type SettingsLoad } from './settings-load.ts';

function load(overrides: Partial<SettingsLoad>): SettingsLoad {
  return {
    data: undefined,
    error: null,
    isPending: true,
    isFetching: true,
    refetch: async () => Promise.resolve(undefined),
    ...overrides,
  };
}

const LOADED = load({ data: { value: 1 }, isPending: false, isFetching: false });
const PENDING = load({});
const FAILED = load({ error: new Error('down'), isPending: false, isFetching: false });
const STALE_AFTER_FAILED_REFRESH = load({ data: { value: 1 }, error: new Error('down'), isPending: false, isFetching: false });

await test('a load without data that failed is reported, so the page shows a retry instead of defaults', () => {
  assert.equal(failedLoad([LOADED, FAILED]), FAILED);
  assert.equal(isSettingsLoadReady([LOADED, FAILED]), false);
});

await test('a page waits while any of its loads is pending', () => {
  assert.equal(failedLoad([LOADED, PENDING]), undefined);
  assert.equal(isSettingsLoadReady([LOADED, PENDING]), false);
});

await test('a page is ready once every load has data, also when a later refresh failed', () => {
  assert.equal(isSettingsLoadReady([LOADED]), true);
  assert.equal(failedLoad([STALE_AFTER_FAILED_REFRESH]), undefined);
  assert.equal(isSettingsLoadReady([LOADED, STALE_AFTER_FAILED_REFRESH]), true);
});
