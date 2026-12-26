import test from 'node:test';
import assert from 'node:assert/strict';
import { monoWav } from './voice-mix.ts';

const HEADER_BYTES = 44;

async function viewOf(blob: Blob): Promise<DataView> {
  return new DataView(await blob.arrayBuffer());
}

function text(view: DataView, offset: number): string {
  return String.fromCharCode(...[0, 1, 2, 3].map((index) => view.getUint8(offset + index)));
}

await test('the mix is a mono wav file with 16 bits per sample', async () => {
  const blob = monoWav(new Float32Array(480), 48_000);
  const view = await viewOf(blob);

  assert.equal(blob.type, 'audio/wav');
  assert.equal(blob.size, HEADER_BYTES + 960);
  assert.deepEqual([0, 8, 12, 36].map((offset) => text(view, offset)), ['RIFF', 'WAVE', 'fmt ', 'data']);
  assert.equal(view.getUint32(4, true), blob.size - 8);
  assert.equal(view.getUint32(16, true), 16);
  assert.equal(view.getUint16(20, true), 1);
  assert.equal(view.getUint16(22, true), 1);
  assert.equal(view.getUint32(24, true), 48_000);
  assert.equal(view.getUint32(28, true), 96_000);
  assert.equal(view.getUint16(32, true), 2);
  assert.equal(view.getUint16(34, true), 16);
  assert.equal(view.getUint32(40, true), 960);
});

await test('samples outside the range are clamped', async () => {
  const view = await viewOf(monoWav(Float32Array.of(0, 0.5, -0.5, 1, -1, 1.7, -3), 48_000));
  const samples = Array.from({ length: 7 }, (_, index) => view.getInt16(HEADER_BYTES + index * 2, true));
  assert.deepEqual(samples, [0, 16_384, -16_383, 32_767, -32_767, 32_767, -32_767]);
});
