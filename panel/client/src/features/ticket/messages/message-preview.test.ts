import assert from 'node:assert/strict';
import test from 'node:test';
import { messagePreview } from './message-preview.ts';

const preview = (content: string, fileName?: string) => messagePreview({ content, attachments: fileName === undefined ? [] : [{ url: '/x', fileName, fileType: '' }] });

await test('a preview is one line of plain text without the quoted message', () => {
  assert.equal(preview('> he was flying\n\n## **Thanks**\n- see [the clip](https://example.com/clip)\n- and `/report`'), 'Thanks see the clip and /report');
  assert.equal(preview('snake_case * 2'), 'snake_case * 2');
});

await test('a message with only a file shows the name of the file', () => {
  assert.equal(preview('', 'clip.mp4'), 'clip.mp4');
  assert.equal(preview('look', 'clip.mp4'), 'look');
  assert.equal(preview(''), '');
});

await test('a very long message is cut', () => {
  assert.equal(preview('a'.repeat(4_000)).length, 160);
  assert.equal(preview(`> ${'a'.repeat(700)}\n\nMy answer`), 'My answer');
});
