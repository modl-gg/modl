import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { repositoryFile } from '../../../../../test-support/repository-files.ts';
import {
  CHEAT_TYPES,
  createLabelDraftStore,
  EMPTY_DRAFTS,
  labelDraftsOf,
  labelReducer,
  labelsToSubmit,
  VERDICTS,
  type LabelAction,
  type LabelDrafts,
} from './label-drafts.ts';

const REPLAY_PROTO = readFileSync(repositoryFile('proto/proto/modl/v1/replay_panel.proto'), 'utf8');

function allowedValues(field: string): string[] {
  const rule = new RegExp(`string ${field} = \\d+ \\[\\(buf\\.validate\\.field\\)\\.string = \\{[^}]*?in: \\[([^\\]]*)\\]`).exec(REPLAY_PROTO);
  return [...(rule?.[1] ?? '').matchAll(/"([^"]+)"/g)].map((match) => match[1] ?? '');
}

const subjects = [{ uuid: 'a', name: 'Alex' }, { uuid: 'b', name: 'Bob' }];
const apply = (actions: readonly LabelAction[]): LabelDrafts => actions.reduce(labelReducer, EMPTY_DRAFTS);

await test('the verdicts and cheat types are the ones the label request accepts', () => {
  assert.deepEqual([...VERDICTS], allowedValues('verdict'));
  assert.deepEqual([...CHEAT_TYPES], allowedValues('type'));
});

await test('nothing is submitted until a verdict is chosen', () => {
  assert.equal(labelsToSubmit(EMPTY_DRAFTS, subjects), null);
  const drafts = apply([{ kind: 'verdict', uuid: 'b', verdict: 'legit' }]);
  assert.deepEqual(labelsToSubmit(drafts, subjects)?.map((label) => label.uuid), ['b']);
});

await test('cheating needs complete ranges for every selected cheat', () => {
  const started = apply([
    { kind: 'verdict', uuid: 'a', verdict: 'cheating' },
    { kind: 'toggle-cheat', uuid: 'a', cheat: 'aim' },
  ]);
  assert.equal(labelsToSubmit(started, subjects), null);
  const rangeId = started.players['a']?.cheats[0]?.ranges[0]?.id ?? -1;
  const complete = apply([
    { kind: 'verdict', uuid: 'a', verdict: 'cheating' },
    { kind: 'toggle-cheat', uuid: 'a', cheat: 'aim' },
    { kind: 'set-range', uuid: 'a', cheat: 'aim', id: rangeId, edge: 'start', timeMs: 1000 },
    { kind: 'set-range', uuid: 'a', cheat: 'aim', id: rangeId, edge: 'end', timeMs: 4000 },
  ]);
  const labels = labelsToSubmit(complete, subjects);
  assert.deepEqual(labels?.[0]?.cheats, [{ type: 'aim', timeRanges: [{ startMs: 1000, endMs: 4000 }] }]);
});

await test('choosing the same verdict again clears it', () => {
  const drafts = apply([{ kind: 'verdict', uuid: 'a', verdict: 'unsure' }, { kind: 'verdict', uuid: 'a', verdict: 'unsure' }]);
  assert.equal(drafts.players['a']?.verdict, null);
});

await test('saved labels become drafts that submit the same labels again', () => {
  const saved = [
    { uuid: 'a', playerName: 'Alex', verdict: 'cheating', confidence: 90, notes: 'late', cheats: [{ type: 'aim', timeRanges: [{ startMs: 0, endMs: 5 }, { startMs: 10, endMs: 20 }] }, { type: 'movement', timeRanges: [{ startMs: 1, endMs: 2 }] }] },
    { uuid: 'b', playerName: 'Bob', verdict: 'legit', confidence: 60, notes: '', cheats: [] },
  ];
  const drafts = labelDraftsOf(saved);
  assert.deepEqual(labelsToSubmit(drafts, subjects), saved);
  const ids = Object.values(drafts.players).flatMap((draft) => draft.cheats.flatMap((cheat) => cheat.ranges.map((range) => range.id)));
  assert.equal(new Set(ids).size, 3);
  assert.ok(!ids.includes(drafts.nextRangeId));
});

await test('verdicts and cheats the panel does not know are left out of the drafts', () => {
  const drafts = labelDraftsOf([
    { uuid: 'a', playerName: 'Alex', verdict: 'suspicious', confidence: 50, notes: '', cheats: [] },
    { uuid: 'b', playerName: 'Bob', verdict: 'cheating', confidence: 50, notes: '', cheats: [{ type: 'teleport', timeRanges: [] }, { type: 'aim', timeRanges: [{ startMs: 1, endMs: 2 }] }] },
  ]);
  assert.deepEqual(Object.keys(drafts.players), ['b']);
  assert.deepEqual(drafts.players['b']?.cheats.map((cheat) => cheat.type), ['aim']);
});

await test('the draft store applies actions and tells its subscribers', () => {
  const store = createLabelDraftStore();
  let changes = 0;
  const unsubscribe = store.subscribe(() => { changes += 1; });
  store.dispatch({ kind: 'verdict', uuid: 'a', verdict: 'legit' });
  assert.equal(store.snapshot().players['a']?.verdict, 'legit');
  unsubscribe();
  store.dispatch({ kind: 'verdict', uuid: 'b', verdict: 'legit' });
  assert.equal(changes, 1);
});

await test('drafts count as edited until they are saved', () => {
  const store = createLabelDraftStore();
  assert.equal(store.edited(), false);
  store.load(labelDraftsOf([{ uuid: 'a', playerName: 'Alex', verdict: 'legit', confidence: 75, notes: '', cheats: [] }]));
  assert.equal(store.edited(), false);
  store.dispatch({ kind: 'notes', uuid: 'a', value: 'checked' });
  assert.equal(store.edited(), true);
  store.markSaved(store.snapshot());
  assert.equal(store.edited(), false);
  assert.equal(store.snapshot().players['a']?.notes, 'checked');
});

await test('an edit made while the labels are being saved is kept and still counts as edited', () => {
  const store = createLabelDraftStore();
  store.dispatch({ kind: 'verdict', uuid: 'a', verdict: 'legit' });
  const submitted = store.snapshot();
  store.dispatch({ kind: 'notes', uuid: 'a', value: 'later' });
  store.markSaved(submitted);
  assert.equal(store.edited(), true);
  assert.equal(store.snapshot().players['a']?.notes, 'later');
});
