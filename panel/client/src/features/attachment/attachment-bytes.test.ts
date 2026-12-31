import test, { mock, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { AttachmentTooLargeError, readAttachment, readAttachmentStart } from './attachment-bytes.ts';

const { signal } = new AbortController();

function answer(status: number, ...chunks: readonly string[]) {
  let cancelled = false;
  const pending = chunks.map((chunk) => new TextEncoder().encode(chunk));
  const body = new ReadableStream<Uint8Array>({
    pull(controller) {
      const next = pending.shift();
      if (next === undefined) controller.close();
      else controller.enqueue(next);
    },
    cancel() { cancelled = true; },
  }, { highWaterMark: 0 });
  mock.method(globalThis, 'fetch', async () => Promise.resolve(new Response(body, { status })));
  return () => cancelled;
}

afterEach(() => { mock.restoreAll(); });

await test('the start of a long file is kept and the rest is not loaded', async () => {
  const cancelled = answer(200, 'abc', 'def', 'ghi');
  const { bytes, truncated } = await readAttachmentStart('/file', 5, signal);
  assert.equal(new TextDecoder().decode(bytes), 'abcde');
  assert.equal(truncated, true);
  assert.equal(cancelled(), true);
});

await test('a file as long as the limit is complete', async () => {
  answer(200, 'abc', 'de');
  const { bytes, truncated } = await readAttachmentStart('/file', 5, signal);
  assert.equal(new TextDecoder().decode(bytes), 'abcde');
  assert.equal(truncated, false);
});

await test('a file above the limit is refused as a whole', async () => {
  answer(200, 'abc', 'def');
  await assert.rejects(readAttachment('/file', 5, signal), AttachmentTooLargeError);
});

await test('an error answer is never shown as the file', async () => {
  answer(404, 'not found');
  await assert.rejects(readAttachmentStart('/file', 50, signal), /404/);
});
