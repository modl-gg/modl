import test from 'node:test';
import assert from 'node:assert/strict';
import type { VoiceTrackInfo, VoiceTranscriptLine } from '@/hooks/data/voice-clips';
import { matchVoiceQuote } from './voice-quote-match.ts';

const TRACKS: readonly VoiceTrackInfo[] = [
  { index: 0, speakerUuid: 'target', speakerName: 'Target', role: 'target', speechMs: 2_000, transcript: 'done' },
  { index: 1, speakerUuid: 'context', speakerName: 'Bystander', role: 'context', speechMs: 2_000, transcript: 'done' },
];

function line(trackIndex: number, segmentIndex: number, lineKey: string, text: string, startMs: number): VoiceTranscriptLine {
  return { trackIndex, segmentIndex, lineKey, startMs, endMs: startMs + 500, text, faint: false };
}

await test('a quote is found by its speaker and line key', () => {
  const quoted = line(1, 1, 'k-second', 'second', 4_000);
  const match = matchVoiceQuote({ speakerUuid: 'context', lineKey: 'k-second' }, TRACKS, [line(1, 0, 'k-first', 'first', 1_000), quoted]);

  assert.deepEqual(match, { track: TRACKS[1], line: quoted });
});

await test('a re-transcribed track that no longer holds the quoted line shows the quote as removed', () => {
  const fullTrack = [line(1, 0, 'k-opening', 'opening', 200), line(1, 1, 'k-other', 'other', 900), line(1, 2, 'k-first', 'first', 1_000)];

  assert.equal(matchVoiceQuote({ speakerUuid: 'context', lineKey: 'k-second' }, TRACKS, fullTrack), null);
});

await test('a quote of a speaker who is no longer in the clip is removed', () => {
  assert.equal(matchVoiceQuote({ speakerUuid: 'gone', lineKey: 'k-first' }, TRACKS, [line(1, 0, 'k-first', 'first', 1_000)]), null);
});
