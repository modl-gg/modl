import test from 'node:test';
import assert from 'node:assert/strict';
import {
  LIVE_TRANSCRIPTION_LIMIT_BOUNDS,
  TRANSCRIPTION_LIMIT_BOUNDS,
  limitsText,
  parsedHintTerms,
  parsedLanguages,
  parsedLimits,
  parsedPrice,
  DEFAULT_LIVE_TRANSCRIPTION_LIMITS,
  DEFAULT_TRANSCRIPTION_LIMITS,
} from './transcription-settings.ts';
import { protoBounds } from '../../../test-support/proto-bounds.ts';

await test('the limit bounds are the bounds of the save request', () => {
  assert.deepEqual(TRANSCRIPTION_LIMIT_BOUNDS, protoBounds('transcription.proto', 'TranscriptionLimits'));
  assert.deepEqual(LIVE_TRANSCRIPTION_LIMIT_BOUNDS, protoBounds('transcription.proto', 'LiveTranscriptionLimits'));
});

await test('the default limits parse back to themselves', () => {
  const parsed = parsedLimits(limitsText(DEFAULT_TRANSCRIPTION_LIMITS, DEFAULT_LIVE_TRANSCRIPTION_LIMITS, 0.006));

  assert.deepEqual(parsed, {
    limits: DEFAULT_TRANSCRIPTION_LIMITS,
    liveLimits: DEFAULT_LIVE_TRANSCRIPTION_LIMITS,
    pricePerAudioMinute: 0.006,
  });
});

await test('a limit outside its range or a bad price fails the whole form', () => {
  const text = limitsText(DEFAULT_TRANSCRIPTION_LIMITS, DEFAULT_LIVE_TRANSCRIPTION_LIMITS, null);

  assert.equal(parsedLimits({ ...text, report: { ...text.report, concurrentJobs: '9' } }), null);
  assert.equal(parsedLimits({ ...text, price: '-1' }), null);
  assert.equal(parsedPrice(''), null);
  assert.equal(parsedPrice('1001'), undefined);
});

await test('languages are lowercased, deduplicated, and capped at four codes', () => {
  assert.deepEqual(parsedLanguages('EN, de de'), ['en', 'de']);
  assert.deepEqual(parsedLanguages(''), []);
  assert.equal(parsedLanguages('en, de, fr, es, it'), null);
  assert.equal(parsedLanguages('english'), null);
});

await test('hint terms are one per line, deduplicated without case, and length checked', () => {
  assert.deepEqual(parsedHintTerms('byteful\n  Survival \nBYTEFUL\n\n'), ['byteful', 'Survival']);
  assert.equal(parsedHintTerms('x'.repeat(33)), null);
});
