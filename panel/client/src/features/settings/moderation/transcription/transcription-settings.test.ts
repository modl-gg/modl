import test from 'node:test';
import assert from 'node:assert/strict';
import {
  LIVE_TRANSCRIPTION_LIMIT_BOUNDS,
  MAX_HINT_TERMS,
  MAX_HINT_TERM_LENGTH,
  MAX_LANGUAGES,
  MAX_PRICE_PER_AUDIO_MINUTE,
  TRANSCRIPTION_LIMIT_BOUNDS,
  limitsText,
  needsReportTranscriptionAcknowledgement,
  parsedHintTerms,
  parsedLanguages,
  parsedLimits,
  parsedPrice,
  DEFAULT_LIVE_TRANSCRIPTION_LIMITS,
  DEFAULT_TRANSCRIPTION_LIMITS,
} from './transcription-settings.ts';

await test('the limit bounds are the bounds of the save request', () => {
  assert.deepEqual(TRANSCRIPTION_LIMIT_BOUNDS, {
    minutesPerHour: { min: 1, max: 6_000 },
    minutesPerDay: { min: 1, max: 100_000 },
    concurrentJobs: { min: 1, max: 8 },
    maxMinutesPerClip: { min: 1, max: 60 },
    autoPerReporterPerHour: { min: 1, max: 1_000 },
    manualPerStaffPerHour: { min: 1, max: 1_000 },
  });
  assert.deepEqual(LIVE_TRANSCRIPTION_LIMIT_BOUNDS, {
    minutesPerHour: { min: 1, max: 6_000 },
    minutesPerDay: { min: 1, max: 100_000 },
    concurrentJobs: { min: 1, max: 8 },
  });
  assert.equal(MAX_PRICE_PER_AUDIO_MINUTE, 1000);
  assert.equal(MAX_LANGUAGES, 4);
  assert.equal(MAX_HINT_TERMS, 100);
  assert.equal(MAX_HINT_TERM_LENGTH, 32);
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

await test('the owner is asked to acknowledge while report transcription is on and the current text is not acknowledged', () => {
  assert.equal(needsReportTranscriptionAcknowledgement('auto', false, true), true);
  assert.equal(needsReportTranscriptionAcknowledgement('onOpen', false, true), true);
  assert.equal(needsReportTranscriptionAcknowledgement('auto', true, true), false);
  assert.equal(needsReportTranscriptionAcknowledgement('off', false, true), false);
});

await test('staff who cannot change what is transcribed are never asked to acknowledge it', () => {
  assert.equal(needsReportTranscriptionAcknowledgement('auto', false, false), false);
});
