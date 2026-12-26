import test from 'node:test';
import assert from 'node:assert/strict';
import { create } from '@bufbuild/protobuf';
import { VoiceClipManifestSchema, VoiceTrackRole } from '@proto/modl/v1/voice_pb.ts';
import { goldenVoiceClip } from '../../../../test-support/golden-voice-clip.ts';
import { readVoiceArchive, type VoiceArchive } from '../../lib/voice-archive.ts';
import { formatClipTime, voiceLanes } from './voice-lanes.ts';

const NO_NAMES: ReadonlyMap<number, string> = new Map();

function archiveWithoutAudio(...roles: VoiceTrackRole[]): VoiceArchive {
  return {
    manifest: create(VoiceClipManifestSchema, { tracks: roles.map((role, index) => ({ index, role })) }),
    entries: [],
    tracks: [],
  };
}

await test('every lane carries its speaker, role, and speech', () => {
  const lanes = voiceLanes(readVoiceArchive(goldenVoiceClip()), new Map([[0, 'Target']]));

  assert.deepEqual(lanes.map(({ index, speakerName, role, spans }) => ({ index, speakerName, role, spans })), [
    { index: 0, speakerName: 'Target', role: 'target', spans: [{ startMs: 400, endMs: 1_200 }] },
    { index: 1, speakerName: '', role: 'context', spans: [{ startMs: 1_600, endMs: 2_200 }] },
  ]);
});

await test('silent packets draw nothing, and the loudest packet fills its lane', () => {
  const [target, context] = voiceLanes(readVoiceArchive(goldenVoiceClip()), NO_NAMES);

  assert.equal(target?.peaks.length, 40);
  assert.equal(target.peaks[0]?.startMs, 400);
  assert.equal(target.peaks.at(-1)?.startMs, 1_180);
  assert.equal(context?.peaks.length, 30);
  assert.equal(context.peaks[0]?.startMs, 1_600);
  for (const { peaks } of [target, context]) {
    assert.equal(Math.max(...peaks.map((peak) => peak.level)), 1);
    assert.ok(peaks.every((peak) => peak.level > 0));
  }
});

await test('an unknown role is drawn as context', () => {
  const lanes = voiceLanes(archiveWithoutAudio(VoiceTrackRole.REPORTER, VoiceTrackRole.UNSPECIFIED), NO_NAMES);
  assert.deepEqual(lanes.map((lane) => lane.role), ['reporter', 'context']);
  assert.deepEqual(lanes.map((lane) => lane.peaks), [[], []]);
});

await test('a clip without tracks has no lanes', () => {
  assert.deepEqual(voiceLanes(archiveWithoutAudio(), NO_NAMES), []);
});

await test('clip times read as minutes and seconds', () => {
  assert.equal(formatClipTime(-20), '0:00');
  assert.equal(formatClipTime(999), '0:00');
  assert.equal(formatClipTime(61_500), '1:01');
  assert.equal(formatClipTime(600_000), '10:00');
});
