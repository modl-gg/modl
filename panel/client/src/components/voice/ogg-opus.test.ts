import test from 'node:test';
import assert from 'node:assert/strict';
import { goldenVoiceClip, voiceFixtureLines } from '../../../../test-support/golden-voice-clip.ts';
import { readVoiceArchive } from '../../lib/voice-archive.ts';
import { OGG_OPUS_REFUSALS, OggOpusError, readOggOpus } from './ogg-opus.ts';

function refusal(action: () => unknown): string {
  try {
    action();
  } catch (error) {
    if (error instanceof OggOpusError) return error.message;
    throw error;
  }
  return 'accepted';
}

await test('every refusal of the ogg reader is one the Java scan gives', () => {
  const shared = new Set(voiceFixtureLines('voice-refusals.txt'));
  for (const message of Object.values(OGG_OPUS_REFUSALS)) assert.ok(shared.has(message), message);
});

await test('the golden tracks read with the channels and packets the Java writer recorded', () => {
  const { tracks } = readVoiceArchive(goldenVoiceClip());
  const recorded = voiceFixtureLines('golden-v1.txt')
    .filter((line) => line.startsWith('track '))
    .map((line) => {
      const [, , , channels, , samples, , packets] = line.split(' ');
      return { channels: Number(channels), durationMs: Number(samples) / 48, packets: Number(packets) };
    });

  assert.deepEqual(tracks.map((track) => {
    const { channels, durationMs, packets } = readOggOpus(track);
    return { channels, durationMs, packets: packets.length };
  }), recorded);
});

await test('packets follow each other from 0 to the end of the track', () => {
  for (const track of readVoiceArchive(goldenVoiceClip()).tracks) {
    const { durationMs, packets } = readOggOpus(track);
    const end = packets.reduce((expectedStart, packet) => {
      assert.equal(packet.startMs, expectedStart);
      return packet.startMs + packet.durationMs;
    }, 0);
    assert.equal(end, durationMs);
  }
});

await test('a damaged ogg page is refused', () => {
  const [track] = readVoiceArchive(goldenVoiceClip()).tracks;
  assert.ok(track !== undefined);
  const damaged = track.slice();
  damaged[100] = (damaged[100] ?? 0) ^ 0xff;
  assert.equal(refusal(() => readOggOpus(damaged)), OGG_OPUS_REFUSALS.invalidPageChecksum);
  assert.equal(refusal(() => readOggOpus(new Uint8Array(4))), OGG_OPUS_REFUSALS.invalidStream);
});
