import test from 'node:test';
import assert from 'node:assert/strict';

import {
  withEvidence,
  withNewEvidenceRow,
  withoutEvidenceRow,
  type PunishmentEvidenceRow,
} from './punishment-evidence-rows.ts';
import type { UploadedEvidenceFile } from '../issue/punishment-request.ts';

const first: UploadedEvidenceFile = { url: '/v1/storage/a.png', fileName: 'a.png', fileType: 'image/png', fileSize: 1 };
const second: UploadedEvidenceFile = { url: '/v1/storage/b.png', fileName: 'b.png', fileType: 'image/png', fileSize: 2 };

const twoRows: readonly PunishmentEvidenceRow[] = [
  { key: 'row-1', text: '', file: null },
  { key: 'row-2', text: 'seen at spawn', file: null },
];

await test('every new row is empty and has a key no present row has', () => {
  const rows = withNewEvidenceRow(withNewEvidenceRow(withNewEvidenceRow([])));
  assert.deepEqual(rows.map((row) => row.key), ['row-1', 'row-2', 'row-3']);
  const reduced = withoutEvidenceRow(rows, 'row-2');
  const refilled = withNewEvidenceRow(reduced);
  assert.deepEqual(refilled.map((row) => row.key), ['row-1', 'row-3', 'row-4']);
  assert.deepEqual(refilled.at(-1), { key: 'row-4', text: '', file: null });
});

await test('an upload that ends after its row was removed changes nothing', () => {
  const rows = withoutEvidenceRow(twoRows, 'row-1');
  assert.deepEqual(withEvidence(rows, 'row-1', { file: first }), rows);
});

await test('two uploads arrive in either order', () => {
  const expected = [
    { key: 'row-1', text: '', file: first },
    { key: 'row-2', text: 'seen at spawn', file: second },
  ];
  assert.deepEqual(withEvidence(withEvidence(twoRows, 'row-1', { file: first }), 'row-2', { file: second }), expected);
  assert.deepEqual(withEvidence(withEvidence(twoRows, 'row-2', { file: second }), 'row-1', { file: first }), expected);
});

await test('a text change keeps the file, and a file change keeps the text', () => {
  const uploaded = withEvidence(twoRows, 'row-2', { file: second });
  assert.deepEqual(withEvidence(uploaded, 'row-2', { text: 'seen twice' })[1], { key: 'row-2', text: 'seen twice', file: second });
  assert.deepEqual(withEvidence(uploaded, 'row-2', { file: null })[1], twoRows[1]);
});
