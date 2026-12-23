import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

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

const PRODUCES_MUTES_GOLDEN = fileURLToPath(
  new URL('../../../../backend/src/test/resources/golden/produces-mutes.txt', import.meta.url),
);

await test('the mute rule for draft types decides every case of the backend golden the same way', () => {
  const rows = readFileSync(PRODUCES_MUTES_GOLDEN, 'utf8').split('\n').filter((row) => row.trim() !== '');
  assert.ok(rows.length > 0);
  for (const row of rows) {
    const [customizable, ordinal, kinds, expected] = row.split('\t');
    assert.ok(customizable !== undefined && ordinal !== undefined && kinds !== undefined && expected !== undefined, row);
    const type = {
      customizable: customizable === 'true',
      ordinal: Number(ordinal),
      durationKinds: kinds === '-' ? [] : kinds.split(','),
    };
    assert.equal(producesMutes(type), expected === 'true', row);
  }
});

await test('mute channels come out in a fixed order without unknown values', () => {
  assert.deepEqual(muteChannelIds([MuteChannel.VOICE, MuteChannel.UNSPECIFIED, MuteChannel.CHAT]), ['chat', 'voice']);
  assert.deepEqual(muteChannelIds([MuteChannel.VOICE]), ['voice']);
  assert.deepEqual(muteChannelIds([]), []);
});
