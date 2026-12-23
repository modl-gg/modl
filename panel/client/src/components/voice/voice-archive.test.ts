import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { OGG_OPUS_REFUSALS, OggOpusError, readOggOpus } from './ogg-opus.ts';
import { VOICE_ARCHIVE_LIMITS, VOICE_ARCHIVE_REFUSALS, VoiceArchiveError, readVoiceArchive } from './voice-archive.ts';

const REPOSITORY = path.resolve(import.meta.dirname, '../../../../..');
const FIXTURES = path.join(REPOSITORY, 'libs/voice-format/src/test/resources/gg/modl/voice/format');

function fixture(name: string): Uint8Array<ArrayBuffer> {
  const file = readFileSync(path.join(FIXTURES, name));
  const bytes = new Uint8Array(file.byteLength);
  bytes.set(file);
  return bytes;
}

function lines(name: string): string[] {
  return readFileSync(path.join(FIXTURES, name), 'utf8').split('\n').filter((line) => line.trim() !== '');
}

function golden(prefix: string): string[][] {
  return lines('golden-v1.txt').filter((line) => line.startsWith(`${prefix} `)).map((line) => line.split(' '));
}

function refusal(action: () => unknown): string {
  try {
    action();
  } catch (error) {
    if (error instanceof VoiceArchiveError || error instanceof OggOpusError) return error.message;
    throw error;
  }
  return 'accepted';
}

function patched(source: Uint8Array<ArrayBuffer>, edit: (bytes: Uint8Array<ArrayBuffer>, view: DataView) => void): Uint8Array<ArrayBuffer> {
  const copy = source.slice();
  edit(copy, new DataView(copy.buffer));
  return copy;
}

void test('every refusal the panel reader gives is one the Java scan gives', () => {
  const shared = new Set(lines('voice-refusals.txt'));
  for (const message of [...Object.values(VOICE_ARCHIVE_REFUSALS), ...Object.values(OGG_OPUS_REFUSALS)]) {
    assert.ok(shared.has(message), message);
  }
});

void test('the panel reader enforces the shared archive limits', () => {
  const limits = new Map(lines('voice-limits.txt').map((line) => {
    const [name, value] = line.split(' ');
    return [name, Number(value)];
  }));
  assert.equal(limits.get('max-compressed-bytes'), VOICE_ARCHIVE_LIMITS.maxCompressedBytes);
  assert.equal(limits.get('max-manifest-bytes'), VOICE_ARCHIVE_LIMITS.maxManifestBytes);
  assert.equal(limits.get('max-tracks'), VOICE_ARCHIVE_LIMITS.maxTracks);
});

void test('the golden clip reads with the entries and tracks the Java writer recorded', () => {
  const archive = readVoiceArchive(fixture('golden-v1.modlvoice'));

  assert.deepEqual(archive.entries.map((entry) => ['entry', entry.name, 'header', String(entry.headerOffset), 'data',
    String(entry.dataOffset), 'size', String(entry.size), 'crc32', entry.crc32.toString(16).padStart(8, '0')]), golden('entry'));
  assert.equal(archive.manifest.durationMs, 3000);
  assert.equal(archive.manifest.targetUuid, '00000000-0000-4000-8000-000000000001');
  for (const [, name, , channels, , , , packets] of golden('track')) {
    const index = Number(name?.slice('tracks/'.length, -'.opus'.length));
    const track = archive.tracks[index];
    assert.ok(track !== undefined, String(name));
    const opus = readOggOpus(track);
    assert.equal(opus.channels, Number(channels));
    assert.equal(opus.packets.length, Number(packets));
    assert.ok(Math.abs(opus.durationMs - 3000) < 20, String(opus.durationMs));
  }
});

void test('crafted archives are refused', () => {
  const clip = fixture('golden-v1.modlvoice');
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

void test('an ordinary zip named like a clip is refused', () => {
  const stored = fixture('golden-v1.modlvoice');
  const deflated = patched(stored, (_, view) => {
    const directory = view.getUint32(stored.byteLength - 22 + 16, true);
    view.setUint16(directory + 10, 8, true);
  });
  assert.equal(refusal(() => readVoiceArchive(deflated)), VOICE_ARCHIVE_REFUSALS.compressed);
});

void test('a damaged ogg page is refused', () => {
  const archive = readVoiceArchive(fixture('golden-v1.modlvoice'));
  const track = archive.tracks[0];
  assert.ok(track !== undefined);
  const damaged = track.slice();
  damaged[100] = (damaged[100] ?? 0) ^ 0xff;
  assert.equal(refusal(() => readOggOpus(damaged)), OGG_OPUS_REFUSALS.invalidPageChecksum);
  assert.equal(refusal(() => readOggOpus(new Uint8Array(4))), OGG_OPUS_REFUSALS.invalidStream);
});
