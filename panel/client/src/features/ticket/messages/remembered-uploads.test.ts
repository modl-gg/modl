import test from 'node:test';
import assert from 'node:assert/strict';
import { RememberedUploads } from './remembered-uploads.ts';

const HOUR = 60 * 60_000;

function harness() {
  let time = 0;
  let sent = 0;
  const uploads = new RememberedUploads<string>(() => time);
  const file = new File(['data'], 'proof.png');
  return {
    file,
    uploads,
    advance: (milliseconds: number) => { time += milliseconds; },
    sentCount: () => sent,
    send: async () => {
      sent += 1;
      return Promise.resolve(`key-${String(sent)}`);
    },
  };
}

await test('a file that was uploaded is not sent again within an hour', async () => {
  const { file, uploads, advance, sentCount, send } = harness();
  assert.equal(await uploads.upload(file, send), 'key-1');
  advance(HOUR - 1);
  assert.equal(await uploads.upload(file, send), 'key-1');
  assert.equal(sentCount(), 1);
  advance(1);
  assert.equal(await uploads.upload(file, send), 'key-2');
});

await test('two uploads of one file at the same time share one request', async () => {
  const { file, uploads, sentCount, send } = harness();
  assert.deepEqual(await Promise.all([uploads.upload(file, send), uploads.upload(file, send)]), ['key-1', 'key-1']);
  assert.equal(sentCount(), 1);
});

await test('a failed upload is sent again', async () => {
  const { file, uploads, send } = harness();
  await assert.rejects(uploads.upload(file, async () => Promise.reject(new Error('offline'))), /offline/);
  assert.equal(await uploads.upload(file, send), 'key-1');
});

await test('another file and a forgotten file are sent', async () => {
  const { file, uploads, sentCount, send } = harness();
  await uploads.upload(file, send);
  await uploads.upload(new File(['data'], 'proof.png'), send);
  assert.equal(sentCount(), 2);
  uploads.forget([file]);
  assert.equal(await uploads.upload(file, send), 'key-3');
});
