import test from 'node:test';
import assert from 'node:assert/strict';
import { goldenVoiceClip, voiceFixtureLines } from '../../../../../test-support/golden-voice-clip.ts';
import { VOICE_ARCHIVE_LIMITS, VOICE_ARCHIVE_REFUSALS, VoiceArchiveError, readVoiceArchive } from './voice-archive.ts';

function golden(prefix: string): string[][] {
  return voiceFixtureLines('golden-v1.txt').filter((line) => line.startsWith(`${prefix} `)).map((line) => line.split(' '));
}

function refusal(action: () => unknown): string {
  try {
    action();
  } catch (error) {
    if (error instanceof VoiceArchiveError) return error.message;
    throw error;
  }
  return 'accepted';
}

function patched(source: Uint8Array<ArrayBuffer>, edit: (bytes: Uint8Array<ArrayBuffer>, view: DataView) => void): Uint8Array<ArrayBuffer> {
  const copy = source.slice();
  edit(copy, new DataView(copy.buffer));
  return copy;
}

await test('every refusal the panel reader gives is one the Java scan gives', () => {
  const shared = new Set(voiceFixtureLines('voice-refusals.txt'));
  for (const message of Object.values(VOICE_ARCHIVE_REFUSALS)) {
    assert.ok(shared.has(message), message);
  }
});

await test('the panel reader enforces the shared archive limits', () => {
  const limits = new Map(voiceFixtureLines('voice-limits.txt').map((line) => {
    const [name, value] = line.split(' ');
    return [name, Number(value)];
  }));
  assert.equal(limits.get('max-compressed-bytes'), VOICE_ARCHIVE_LIMITS.maxCompressedBytes);
  assert.equal(limits.get('max-manifest-bytes'), VOICE_ARCHIVE_LIMITS.maxManifestBytes);
  assert.equal(limits.get('max-tracks'), VOICE_ARCHIVE_LIMITS.maxTracks);
});

await test('the golden clip reads with the entries and tracks the Java writer recorded', () => {
  const archive = readVoiceArchive(goldenVoiceClip());

  assert.deepEqual(archive.entries.map((entry) => ['entry', entry.name, 'header', String(entry.headerOffset), 'data',
    String(entry.dataOffset), 'size', String(entry.size), 'crc32', entry.crc32.toString(16).padStart(8, '0')]), golden('entry'));
  assert.equal(archive.manifest.durationMs, 3000);
  assert.equal(archive.manifest.targetUuid, '00000000-0000-4000-8000-000000000001');
  assert.deepEqual(archive.tracks.map((track, index) => [`tracks/${String(index)}.opus`, String(track.byteLength)]),
    golden('entry').filter(([, name]) => name?.startsWith('tracks/')).map((entry) => [entry[1], entry[7]]));
});

await test('crafted archives are refused', () => {
  const clip = goldenVoiceClip();
  const end = clip.byteLength - 22;

  assert.equal(refusal(() => readVoiceArchive(clip.slice(0, clip.byteLength - 3))), VOICE_ARCHIVE_REFUSALS.truncated);
  assert.equal(refusal(() => readVoiceArchive(new Uint8Array([0x50, 0x4b, 0x03, 0x04]))), VOICE_ARCHIVE_REFUSALS.truncated);
  assert.equal(refusal(() => readVoiceArchive(patched(clip, (_, view) => { view.setUint16(8, 8, true); }))),
    VOICE_ARCHIVE_REFUSALS.centralMismatch);
  assert.equal(refusal(() => readVoiceArchive(patched(clip, (bytes) => { bytes[200] = (bytes[200] ?? 0) ^ 0xff; }))),
    VOICE_ARCHIVE_REFUSALS.checksum);
  const withComment = new Uint8Array(clip.byteLength + 4);
  withComment.set(clip);
  new DataView(withComment.buffer).setUint16(end + 20, 4, true);
  assert.equal(refusal(() => readVoiceArchive(withComment)), VOICE_ARCHIVE_REFUSALS.zipComment);
  const prefixed = new Uint8Array(clip.byteLength + 1);
  prefixed.set(clip, 1);
  assert.notEqual(refusal(() => readVoiceArchive(prefixed)), 'accepted');
});

await test('an ordinary zip named like a clip is refused', () => {
  const stored = goldenVoiceClip();
  const deflated = patched(stored, (_, view) => {
    const directory = view.getUint32(stored.byteLength - 22 + 16, true);
    view.setUint16(directory + 10, 8, true);
  });
  assert.equal(refusal(() => readVoiceArchive(deflated)), VOICE_ARCHIVE_REFUSALS.compressed);
});
