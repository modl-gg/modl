import test from 'node:test';
import assert from 'node:assert/strict';

import { VoiceScope } from '@proto/modl/v1/common_pb.ts';
import { MuteChannel } from '@proto/modl/v1/punishment_pb.ts';
import {
  VOICE_SCOPE_CHOICES,
  muteChannelIds,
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

await test('mute channels come out in a fixed order without unknown values', () => {
  assert.deepEqual(muteChannelIds([MuteChannel.VOICE, MuteChannel.UNSPECIFIED, MuteChannel.CHAT]), ['chat', 'voice']);
  assert.deepEqual(muteChannelIds([MuteChannel.VOICE]), ['voice']);
  assert.deepEqual(muteChannelIds([]), []);
});
