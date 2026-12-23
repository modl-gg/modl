import test from 'node:test';
import assert from 'node:assert/strict';

import { PRIVACY_CONTACT_MAX_LENGTH, VOICE_SETTING_RANGES } from './voice-setting-bounds.ts';

void test('the voice setting bounds are the ranges of the voice settings wire rules', () => {
  assert.deepEqual(VOICE_SETTING_RANGES, {
    windowSeconds: { min: 30, max: 300 },
    maxContextSpeakers: { min: 1, max: 14 },
    memoryShareMb: { min: 8, max: 512 },
    clipSeconds: { min: 15, max: 300 },
  });
  assert.equal(PRIVACY_CONTACT_MAX_LENGTH, 256);
});
