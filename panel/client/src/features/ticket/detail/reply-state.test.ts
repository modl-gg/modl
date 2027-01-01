import test from 'node:test';
import assert from 'node:assert/strict';

import { afterArrival, afterFailure, afterSuccess, hasReply, INITIAL_REPLY_DRAFT, INITIAL_REPLY_STATE, type ReplyDraft } from './reply-state.ts';

const written = (text: string, files: readonly File[] = []): ReplyDraft => ({ ...INITIAL_REPLY_DRAFT, text, files });
const stored = (id: string, content: string, fileNames: readonly string[] = []) => ({
  id, content, attachments: fileNames.map((fileName) => ({ url: '', fileName, fileType: '' })),
});

await test('an unanswered reply returns to the box and leaves it once the ticket has it', () => {
  const sent = written('on it ');
  const returned = afterFailure(INITIAL_REPLY_STATE, sent, 'r1');
  assert.deepEqual(returned, { draft: sent, unansweredId: 'r1' });
  assert.equal(afterArrival(returned, [stored('r0', 'on it')]), returned);
  assert.equal(afterArrival(returned, [stored('r1', 'on it')]), INITIAL_REPLY_STATE);
});

await test('text and files added while waiting stay when the reply arrives late', () => {
  const log = new File([''], 'latest.log');
  const clip = new File([''], 'clip.mp4');
  const returned = afterFailure({ draft: written('one more thing', [clip]), unansweredId: undefined }, written('on it', [log]), 'r1');
  assert.equal(returned.draft.text, 'on it\n\none more thing');
  assert.deepEqual(returned.draft.files, [log, clip]);

  const settled = afterArrival(returned, [stored('r1', 'on it', ['latest.log'])]);
  assert.equal(settled.draft.text, 'one more thing');
  assert.deepEqual(settled.draft.files, [clip]);
  assert.equal(settled.unansweredId, undefined);
});

await test('spaces at the end of the sent text do not keep it in the box', () => {
  const returned = afterFailure({ draft: written('next'), unansweredId: undefined }, written('on it '), 'r1');
  assert.equal(afterArrival(returned, [stored('r1', 'on it')]).draft.text, 'next');
});

await test('a new file with the name of a stored one stays', () => {
  const first = new File(['1'], 'image.png');
  const second = new File(['2'], 'image.png');
  const returned = afterFailure({ draft: written('', [second]), unansweredId: undefined }, written('look', [first]), 'r1');
  const { draft } = afterArrival(returned, [stored('r1', 'look', ['image.png'])]);
  assert.equal(draft.files.length, 1);
  assert.equal(draft.files[0], second);
});

await test('a returned reply sent together with new text only loses the part that was stored', () => {
  const both = written('on it\n\none more thing');
  const refused = afterFailure(INITIAL_REPLY_STATE, both, 'r1');
  assert.equal(afterArrival(refused, [stored('r1', 'on it')]).draft.text, 'one more thing');
});

await test('a returned reply that was rewritten is kept', () => {
  const rewritten = { draft: written('on it, give me a minute'), unansweredId: 'r1' };
  assert.equal(afterArrival(rewritten, [stored('r1', 'on it')]).draft.text, 'on it, give me a minute');
});

await test('a delivered reply keeps what was typed since', () => {
  const sent = written('on it');
  assert.deepEqual(afterSuccess({ draft: sent, unansweredId: 'r1' }, sent), INITIAL_REPLY_STATE);
  assert.equal(afterSuccess({ draft: written('next'), unansweredId: undefined }, sent).draft.text, 'next');
});

await test('a file without text is a reply, and leaves the box once the ticket has it', () => {
  const sent = written(' ', [new File([''], 'clip.mp4')]);
  assert.equal(hasReply(sent), true);
  assert.equal(hasReply(written(' ')), false);
  assert.equal(hasReply(written('\u00a0\u200b')), false);
  assert.equal(afterArrival(afterFailure(INITIAL_REPLY_STATE, sent, 'r1'), [stored('r1', '', ['clip.mp4'])]), INITIAL_REPLY_STATE);
});
