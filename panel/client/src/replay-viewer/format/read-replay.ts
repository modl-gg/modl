import { readReplayV4 } from './read-replay-v4.ts';
import { decodeFrames } from './read-replay-v5.ts';
import { readStream } from '@/lib/read-stream.ts';
import { MAX_COMPRESSED_BYTES, MAX_UNCOMPRESSED_BYTES } from './replay-limits.ts';
import { type ParsedReplay, REPLAY_MAGIC, ReplayFormatError } from './replay-model.ts';

const CURRENT_VERSION = 5;

export async function gunzip(bytes: Uint8Array<ArrayBuffer>): Promise<Uint8Array<ArrayBuffer>> {
  const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('gzip'));
  try {
    return await readStream(stream, MAX_UNCOMPRESSED_BYTES, () => new ReplayFormatError('unpackedTooLarge'));
  } catch (error) {
    if (error instanceof ReplayFormatError) throw error;
    throw new ReplayFormatError('notGzip');
  }
}

const FIRST_LEGACY_VERSION = 1;
const GZIP_MAGIC: readonly number[] = [0x1f, 0x8b];

type ReplayReader = 'framed' | 'legacy';

function startsWith(bytes: Uint8Array, prefix: readonly number[]): boolean {
  return prefix.every((byte, index) => bytes[index] === byte);
}

function versionOf(bytes: Uint8Array): number {
  return ((bytes[4] ?? 0) << 8) | (bytes[5] ?? 0);
}

function declaredReader(formatVersion: number): ReplayReader {
  if (formatVersion === CURRENT_VERSION) return 'framed';
  if (formatVersion >= FIRST_LEGACY_VERSION && formatVersion < CURRENT_VERSION) return 'legacy';
  throw new ReplayFormatError('unsupportedFormat');
}

function sniffedReader(bytes: Uint8Array): ReplayReader {
  if (startsWith(bytes, GZIP_MAGIC)) return 'legacy';
  if (!startsWith(bytes, REPLAY_MAGIC)) throw new ReplayFormatError('notAReplay');
  const version = versionOf(bytes);
  if (version < CURRENT_VERSION) return 'legacy';
  if (version !== CURRENT_VERSION) throw new ReplayFormatError('unsupportedFormat');
  return 'framed';
}

async function readLegacy(bytes: Uint8Array<ArrayBuffer>): Promise<ParsedReplay> {
  return readReplayV4(startsWith(bytes, GZIP_MAGIC) ? await gunzip(bytes) : bytes);
}

async function readFramed(bytes: Uint8Array<ArrayBuffer>): Promise<ParsedReplay> {
  if (!startsWith(bytes, REPLAY_MAGIC)) throw new ReplayFormatError('notAReplay');
  if (versionOf(bytes) !== CURRENT_VERSION) throw new ReplayFormatError('unsupportedFormat');
  return decodeFrames(await gunzip(bytes.subarray(6)));
}

export async function readReplay(buffer: ArrayBuffer, formatVersion: number | null): Promise<ParsedReplay> {
  const bytes = new Uint8Array(buffer);
  if (bytes.length > MAX_COMPRESSED_BYTES) throw new ReplayFormatError('fileTooLarge');
  if (bytes.length < 6) throw new ReplayFormatError('fileTooShort');
  switch (formatVersion === null ? sniffedReader(bytes) : declaredReader(formatVersion)) {
    case 'legacy':
      return readLegacy(bytes);
    case 'framed':
      return readFramed(bytes);
  }
}
