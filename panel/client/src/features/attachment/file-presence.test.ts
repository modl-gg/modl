import test from 'node:test';
import assert from 'node:assert/strict';
import { isFileGone } from './file-presence.ts';

const FILE = '/v1/storage/objects/modl_instance/ticket/shot.png?download=true';

await test('only a missing file counts as gone, and nothing is downloaded to find out', async (context) => {
  const requests: unknown[] = [];
  const statuses = [404, 200, 503, 429];
  context.mock.method(globalThis, 'fetch', async (url: string, options: RequestInit) => {
    requests.push([url, options.method, options.redirect]);
    return Promise.resolve(new Response(null, { status: statuses[requests.length - 1] ?? 200 }));
  });

  const answers = [];
  for (const status of statuses) answers.push([status, await isFileGone(FILE)]);

  assert.deepEqual(answers, [[404, true], [200, false], [503, false], [429, false]]);
  assert.deepEqual(requests[0], [FILE, 'HEAD', 'manual']);
});

await test('a file is not called gone when the server cannot be reached', async (context) => {
  context.mock.method(globalThis, 'fetch', async () => Promise.reject(new TypeError('offline')));
  assert.equal(await isFileGone(FILE), false);
});
