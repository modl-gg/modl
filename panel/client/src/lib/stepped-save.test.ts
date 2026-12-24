import test from 'node:test';
import assert from 'node:assert/strict';

import { steppedSave } from './stepped-save.ts';

interface Value {
  readonly first: number;
  readonly second: number;
}

interface Snapshot {
  readonly version: number;
  readonly value: Value;
}

function server(initial: Snapshot) {
  const sent: string[] = [];
  let stored = initial;
  let failure: string | null = null;
  const accept = (field: keyof Value) => async (base: Snapshot, value: Value): Promise<Snapshot> => {
    sent.push(`${field}@${String(base.version)}`);
    if (failure === field) return Promise.reject(new Error('unavailable'));
    if (base.version !== stored.version) return Promise.reject(new Error('stale'));
    stored = { version: stored.version + 1, value: { ...stored.value, [field]: value[field] } };
    return Promise.resolve(stored);
  };
  const save = steppedSave<Snapshot, Value>({
    steps: [
      { needed: (base, value) => base.value.first !== value.first, send: accept('first') },
      { needed: (base, value) => base.value.second !== value.second, send: accept('second') },
    ],
    confirmUnchanged: accept('second'),
  });
  return {
    save,
    sent,
    failOn: (field: string | null) => {
      failure = field;
    },
  };
}

await test('a retry after the second step failed continues from the committed first step', async () => {
  const base: Snapshot = { version: 3, value: { first: 1, second: 1 } };
  const { save, sent, failOn } = server(base);
  const value: Value = { first: 2, second: 2 };
  const committed: number[] = [];

  failOn('second');
  await assert.rejects(save(base, value, (saved) => { committed.push(saved.version); }), /unavailable/);
  failOn(null);
  const saved = await save(base, value);

  assert.deepEqual(sent, ['first@3', 'second@4', 'second@4']);
  assert.deepEqual(committed, [4]);
  assert.deepEqual(saved, { version: 5, value });
});

await test('a step that changes nothing is not sent', async () => {
  const base: Snapshot = { version: 3, value: { first: 1, second: 1 } };
  const { save, sent } = server(base);

  await save(base, { first: 2, second: 1 });

  assert.deepEqual(sent, ['first@3']);
});

await test('a value equal to an outdated base is still checked against the stored version', async () => {
  const { save } = server({ version: 4, value: { first: 9, second: 1 } });
  const base: Snapshot = { version: 3, value: { first: 1, second: 1 } };

  await assert.rejects(save(base, base.value), /stale/);
});
