import test from 'node:test';
import assert from 'node:assert/strict';

import { ProcessingAcknowledgementKind } from '@proto/modl/v1/settings_pb.ts';
import { VoiceContextPolicy, VoiceMutesMode } from '@proto/modl/v1/voice_pb.ts';
import type { VersionedVoiceChatSettings, VoiceChatValue } from '@/features/settings/moderation/voice-chat/voice-chat-settings';
import { voiceSaveChangesDataFlow, voiceSaveRequest } from './voice-chat-save.ts';

const VALUE: VoiceChatValue = {
  policy: { enforceVoiceMutes: true, memoryShareMb: 32, clipSeconds: 60 },
  flow: {
    evidenceEnabled: true,
    bufferEveryone: false,
    windowSeconds: 120,
    contextSpeakers: 'targetAndConversation',
    maxContextSpeakers: 4,
    privacyContact: 'staff@example.com',
  },
};

const BASE: VersionedVoiceChatSettings = {
  value: VALUE,
  version: 4,
  evidenceChoiceMadeAt: null,
  acknowledgements: [],
  requirements: { voiceEvidence: 2 },
};

await test('a policy change is sent without the fields only the owner may change', () => {
  const write = {
    base: BASE,
    value: { ...VALUE, policy: { ...VALUE.policy, enforceVoiceMutes: false } },
    acknowledgeEvidence: false,
  };

  const request = voiceSaveRequest(write);

  assert.equal(voiceSaveChangesDataFlow(write), false);
  assert.equal(request.expectedVersion, 4n);
  assert.equal(request.voiceMutes, VoiceMutesMode.OFF);
  assert.equal(request.evidenceEnabled, undefined);
  assert.equal(request.contextSpeakers, undefined);
  assert.equal(request.privacyContact, undefined);
  assert.deepEqual(request.acknowledgements, []);
});

await test('a changed evidence setting is sent as a data flow change without an acknowledgement', () => {
  const write = {
    base: BASE,
    value: { ...VALUE, flow: { ...VALUE.flow, contextSpeakers: 'targetOnly' as const, privacyContact: ' owner@example.com ' } },
    acknowledgeEvidence: false,
  };

  const request = voiceSaveRequest(write);

  assert.equal(voiceSaveChangesDataFlow(write), true);
  assert.equal(request.contextSpeakers, VoiceContextPolicy.TARGET_ONLY);
  assert.equal(request.privacyContact, 'owner@example.com');
  assert.deepEqual(request.acknowledgements, []);
});

await test('a new acknowledgement alone is sent as a data flow change with the revision that was shown', () => {
  const write = { base: BASE, value: VALUE, acknowledgeEvidence: true };

  assert.equal(voiceSaveChangesDataFlow(write), true);
  assert.deepEqual(voiceSaveRequest(write).acknowledgements.map(({ kind, textRevision }) => ({ kind, textRevision })), [
    { kind: ProcessingAcknowledgementKind.VOICE_EVIDENCE, textRevision: 2 },
  ]);
});
