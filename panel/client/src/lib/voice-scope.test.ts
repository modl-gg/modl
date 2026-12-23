import test from 'node:test';
import assert from 'node:assert/strict';

import { VoiceScope } from '@proto/modl/v1/common_pb.ts';
import { MuteChannel } from '@proto/modl/v1/punishment_pb.ts';
import {
  VOICE_SCOPE_CHOICES,
  muteChannelIds,
  mutesVoiceByDefault,
  offersVoiceToggle,
  producesMutes,
  voiceScopeChoiceOf,
  voiceScopeOf,
} from './voice-scope.ts';

await test('every scope choice survives the trip through the wire enum', () => {
  for (const choice of VOICE_SCOPE_CHOICES) {
    assert.equal(voiceScopeChoiceOf(voiceScopeOf(choice)), choice);
  }
  assert.equal(voiceScopeChoiceOf(VoiceScope.UNSPECIFIED), null);
  assert.equal(voiceScopeChoiceOf(undefined), null);
});

await test('only scopes that mute chat offer a voice toggle, and only chat alone leaves voice off by default', () => {
  assert.equal(offersVoiceToggle('chat'), true);
  assert.equal(offersVoiceToggle('chatAndVoice'), true);
  assert.equal(offersVoiceToggle('voice'), false);
  assert.equal(offersVoiceToggle(null), false);
  assert.equal(mutesVoiceByDefault('chat'), false);
  assert.equal(mutesVoiceByDefault('chatAndVoice'), true);
  assert.equal(mutesVoiceByDefault('voice'), true);
});

await test('a custom type produces mutes when one of its durations is a mute, a core type only when it is the manual mute', () => {
  assert.equal(producesMutes({ customizable: true, ordinal: 9, durationKinds: ['ban', 'permanent mute'] }), true);
  assert.equal(producesMutes({ customizable: true, ordinal: 9, durationKinds: ['ban', 'permanent ban'] }), false);
  assert.equal(producesMutes({ customizable: true, ordinal: 9, durationKinds: [] }), false);
  assert.equal(producesMutes({ customizable: false, ordinal: 1, durationKinds: [] }), true);
  assert.equal(producesMutes({ customizable: false, ordinal: 2, durationKinds: ['mute'] }), false);
});

await test('mute channels come out in a fixed order without unknown values', () => {
  assert.deepEqual(muteChannelIds([MuteChannel.VOICE, MuteChannel.UNSPECIFIED, MuteChannel.CHAT]), ['chat', 'voice']);
  assert.deepEqual(muteChannelIds([MuteChannel.VOICE]), ['voice']);
  assert.deepEqual(muteChannelIds([]), []);
});
