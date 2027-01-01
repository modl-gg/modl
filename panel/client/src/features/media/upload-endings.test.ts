import test from 'node:test';
import assert from 'node:assert/strict';
import { acceptedFiles, splitBySupport } from './upload-endings.ts';

const ENDINGS = { jpg: 'image/jpeg', jpeg: 'image/jpeg', log: 'text/plain', yml: 'application/yaml', zip: 'application/zip' };

await test('a file gets the type of its ending, whatever the browser says', () => {
  const files = [
    new File(['a'], 'latest.log', { lastModified: 5 }),
    new File(['b'], 'mods.ZIP', { type: 'application/x-zip-compressed' }),
    new File(['c'], 'shot.jpg.', { type: 'image/png' }),
  ];

  const { supported, unsupported } = splitBySupport(files, ENDINGS);

  assert.deepEqual(supported.map(({ name, type, size }) => [name, type, size]), [
    ['latest.log', 'text/plain', 1],
    ['mods.ZIP', 'application/zip', 1],
    ['shot.jpg.', 'image/jpeg', 1],
  ]);
  assert.equal(supported[0]?.lastModified, 5);
  assert.deepEqual(unsupported, []);
});

await test('a file without a known ending is left out', () => {
  const files = ['run.exe', 'shot.jpg.lnk', 'jpg', 'a.constructor', 'log.'].map((name) => new File(['a'], name, { type: 'image/jpeg' }));

  assert.deepEqual(splitBySupport(files, ENDINGS), { supported: [], unsupported: files });
});

await test('the file dialog offers every type and ending once', () => {
  assert.equal(
    acceptedFiles(ENDINGS),
    'image/jpeg,text/plain,application/yaml,application/zip,.jpg,.jpeg,.log,.yml,.zip',
  );
});
