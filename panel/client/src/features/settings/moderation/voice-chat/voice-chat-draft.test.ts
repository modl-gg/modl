import test from 'node:test';
import assert from 'node:assert/strict';
import type { VoiceChatValue } from '@/features/settings/moderation/voice-chat/voice-chat-settings';
import { draftOf, rangesOf, valueOf, type VoiceChatDraft } from './voice-chat-draft.ts';

const STORED: VoiceChatValue = {
  policy: { enforceVoiceMutes: true, memoryShareMb: 32, clipSeconds: 60 },
  flow: {
    evidenceEnabled: true,
    bufferEveryone: false,
    windowSeconds: 120,
    contextSpeakers: 'targetAndConversation',
    maxContextSpeakers: 4,
    privacyContact: 'privacy@example.com',
  },
};

function edited(change: Partial<VoiceChatDraft>, numbers: Partial<VoiceChatDraft['numbers']> = {}): VoiceChatDraft {
  const draft = draftOf(STORED);
  return { ...draft, ...change, numbers: { ...draft.numbers, ...numbers } };
}

await test('an untouched draft is the stored value', () => {
  assert.deepEqual(valueOf(draftOf(STORED), STORED), STORED);
});

await test('with evidence off the hidden numbers are never checked and keep their stored values', () => {
  const draft = edited({ evidenceEnabled: false }, { windowSeconds: '', maxContextSpeakers: 'x', memoryShareMb: '0', clipSeconds: '99999' });
  assert.deepEqual(valueOf(draft, STORED), { ...STORED, flow: { ...STORED.flow, evidenceEnabled: false } });
});

await test('an invalid number that is shown is refused', () => {
  for (const setting of ['windowSeconds', 'maxContextSpeakers', 'memoryShareMb', 'clipSeconds'] as const) {
    assert.equal(valueOf(edited({}, { [setting]: '' }), STORED), null, setting);
  }
});

await test('the speaker limit counts only while a conversation is kept', () => {
  const draft = edited({ contextSpeakers: 'targetOnly' }, { maxContextSpeakers: '' });
  assert.deepEqual(valueOf(draft, STORED), { ...STORED, flow: { ...STORED.flow, contextSpeakers: 'targetOnly' } });
});

await test('a clip is never longer than the window', () => {
  assert.equal(rangesOf(draftOf(STORED).numbers).clipSeconds.max <= STORED.flow.windowSeconds, true);
  assert.equal(valueOf(edited({}, { windowSeconds: '60', clipSeconds: '61' }), STORED), null);
  assert.notEqual(valueOf(edited({}, { windowSeconds: '60', clipSeconds: '60' }), STORED), null);
});

await test('the privacy contact is trimmed', () => {
  assert.equal(valueOf(edited({ privacyContact: '  us  ' }), STORED)?.flow.privacyContact, 'us');
});
