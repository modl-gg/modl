import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  LIVE_TRANSCRIPTION_LIMIT_BOUNDS,
  TRANSCRIPTION_LIMIT_BOUNDS,
  limitsText,
  parsedHintTerms,
  parsedLanguages,
  parsedLimits,
  parsedPrice,
  transcriptionConnectionWrite,
  DEFAULT_LIVE_TRANSCRIPTION_LIMITS,
  DEFAULT_TRANSCRIPTION_LIMITS,
} from './transcription-settings.ts';

const TRANSCRIPTION_PROTO = new URL('../../../../proto/proto/modl/v1/transcription.proto', import.meta.url);
const RULE = /json_name = "(\w+)",\s*\(buf\.validate\.field\)\.int32 = \{\s*gte: (\d+)\s*lte: (\d+)\s*\}/g;

function protoBounds(message: string): Record<string, { min: number; max: number }> {
  const body = new RegExp(`message ${message} \\{([\\s\\S]*?)\\n\\}`, 'u').exec(readFileSync(TRANSCRIPTION_PROTO, 'utf8'))?.[1];
  assert.ok(body !== undefined);
  const bounds: Record<string, { min: number; max: number }> = {};
  for (const [, field, min, max] of body.matchAll(RULE)) {
    assert.ok(field !== undefined && min !== undefined && max !== undefined);
    bounds[field] = { min: Number(min), max: Number(max) };
  }
  return bounds;
}

await test('the limit bounds are the bounds of the save request', () => {
  assert.deepEqual(TRANSCRIPTION_LIMIT_BOUNDS, protoBounds('TranscriptionLimits'));
  assert.deepEqual(LIVE_TRANSCRIPTION_LIMIT_BOUNDS, protoBounds('LiveTranscriptionLimits'));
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

await test('an accepted training warning alone saves only the acknowledgement of an existing connection', () => {
  const unchanged = { connectionChanged: false, needsTraining: true, trainingAccepted: true, connectionExists: true };
  assert.equal(transcriptionConnectionWrite(unchanged), 'acknowledgement');
  assert.equal(transcriptionConnectionWrite({ ...unchanged, trainingAccepted: false }), 'none');
  assert.equal(transcriptionConnectionWrite({ ...unchanged, connectionExists: false }), 'none');
  assert.equal(transcriptionConnectionWrite({ ...unchanged, needsTraining: false }), 'none');
  assert.equal(transcriptionConnectionWrite({ ...unchanged, connectionChanged: true }), 'connection');
});
