const MIX_SAMPLE_RATE = 48_000;
const WAV_HEADER_BYTES = 44;
const PCM_BYTES_PER_SAMPLE = 2;
const PCM_MAX = 0x7fff;

function writeAscii(view: DataView, offset: number, text: string): void {
  for (let index = 0; index < text.length; index++) view.setUint8(offset + index, text.charCodeAt(index));
}

export function monoWav(samples: Float32Array, sampleRate: number): Blob {
  const dataBytes = samples.length * PCM_BYTES_PER_SAMPLE;
  const buffer = new ArrayBuffer(WAV_HEADER_BYTES + dataBytes);
  const view = new DataView(buffer);
  writeAscii(view, 0, 'RIFF');
  view.setUint32(4, 36 + dataBytes, true);
  writeAscii(view, 8, 'WAVE');
  writeAscii(view, 12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * PCM_BYTES_PER_SAMPLE, true);
  view.setUint16(32, PCM_BYTES_PER_SAMPLE, true);
  view.setUint16(34, 16, true);
  writeAscii(view, 36, 'data');
  view.setUint32(40, dataBytes, true);
  let offset = WAV_HEADER_BYTES;
  for (const sample of samples) {
    const clamped = Math.max(-1, Math.min(1, sample));
    view.setInt16(offset, Math.round(clamped * PCM_MAX), true);
    offset += PCM_BYTES_PER_SAMPLE;
  }
  return new Blob([buffer], { type: 'audio/wav' });
}

export function canMixVoice(): boolean {
  return typeof OfflineAudioContext !== 'undefined';
}

export async function mixVoiceTracks(tracks: readonly Uint8Array<ArrayBuffer>[], durationMs: number): Promise<Blob> {
  const length = Math.max(1, Math.ceil((durationMs / 1000) * MIX_SAMPLE_RATE));
  const context = new OfflineAudioContext(1, length, MIX_SAMPLE_RATE);
  for (const track of tracks) {
    const decoded = await context.decodeAudioData(track.slice().buffer);
    const source = context.createBufferSource();
    source.buffer = decoded;
    source.connect(context.destination);
    source.start(0);
  }
  const rendered = await context.startRendering();
  return monoWav(rendered.getChannelData(0), MIX_SAMPLE_RATE);
}
