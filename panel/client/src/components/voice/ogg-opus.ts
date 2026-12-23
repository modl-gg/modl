export const OGG_OPUS_REFUSALS = {
  invalidStream: 'invalid ogg stream',
  invalidPageChecksum: 'invalid page checksum',
  invalidHead: 'invalid opus head',
  invalidTags: 'invalid opus tags',
  invalidPacket: 'invalid opus packet',
  granuleOrder: 'granule positions out of order',
  unsupportedChannels: 'unsupported channel count',
} as const;

export type OggOpusRefusal = keyof typeof OGG_OPUS_REFUSALS;

export class OggOpusError extends Error {
  readonly refusal: OggOpusRefusal;

  constructor(refusal: OggOpusRefusal) {
    super(OGG_OPUS_REFUSALS[refusal]);
    this.name = 'OggOpusError';
    this.refusal = refusal;
  }
}

export interface OpusPacket {
  readonly startMs: number;
  readonly durationMs: number;
  readonly bytes: number;
}

export interface OggOpusTrack {
  readonly channels: number;
  readonly preSkip: number;
  readonly durationMs: number;
  readonly packets: readonly OpusPacket[];
}

const CAPTURE = [0x4f, 0x67, 0x67, 0x53];
const PAGE_HEADER_BYTES = 27;
const OPUS_HEAD = 'OpusHead';
const OPUS_TAGS = 'OpusTags';
const SAMPLES_PER_MS = 48;
const CONTINUED_FLAG = 0x01;
const MAX_CHANNELS = 2;
const FRAME_SAMPLES_SILK = [480, 960, 1920, 2880];
const FRAME_SAMPLES_HYBRID = [480, 960];
const FRAME_SAMPLES_CELT = [120, 240, 480, 960];

const OGG_CRC_TABLE = buildOggCrcTable();

function buildOggCrcTable(): Uint32Array {
  const table = new Uint32Array(256);
  for (let index = 0; index < 256; index++) {
    let value = index << 24;
    for (let bit = 0; bit < 8; bit++) {
      value = (value & 0x80000000) !== 0 ? (value << 1) ^ 0x04c11db7 : value << 1;
    }
    table[index] = value >>> 0;
  }
  return table;
}

function oggCrc(page: Uint8Array): number {
  let crc = 0;
  for (let index = 0; index < page.byteLength; index++) {
    const byte = index >= 22 && index < 26 ? 0 : page[index] ?? 0;
    crc = ((crc << 8) ^ (OGG_CRC_TABLE[((crc >>> 24) ^ byte) & 0xff] ?? 0)) >>> 0;
  }
  return crc;
}

function refuse(refusal: OggOpusRefusal): never {
  throw new OggOpusError(refusal);
}

function startsWith(data: Uint8Array, text: string): boolean {
  if (data.byteLength < text.length) return false;
  for (let index = 0; index < text.length; index++) {
    if (data[index] !== text.charCodeAt(index)) return false;
  }
  return true;
}

function frameSamples(toc: number): number {
  const config = toc >> 3;
  const table = config < 12 ? FRAME_SAMPLES_SILK : config < 16 ? FRAME_SAMPLES_HYBRID : FRAME_SAMPLES_CELT;
  return table[config < 12 ? config % 4 : config < 16 ? config % 2 : config % 4] ?? 0;
}

export function opusPacketSamples(packet: Uint8Array): number {
  const toc = packet[0];
  if (toc === undefined) return refuse('invalidPacket');
  const code = toc & 0x03;
  const frames = code === 0 ? 1 : code === 3 ? (packet[1] ?? 0) & 0x3f : 2;
  if (frames === 0) refuse('invalidPacket');
  return frames * frameSamples(toc);
}

interface Page {
  readonly flags: number;
  readonly granule: bigint;
  readonly segments: readonly number[];
  readonly body: Uint8Array;
  readonly next: number;
}

function readPage(data: Uint8Array<ArrayBuffer>, offset: number): Page {
  if (offset + PAGE_HEADER_BYTES > data.byteLength) refuse('invalidStream');
  for (let index = 0; index < CAPTURE.length; index++) {
    if (data[offset + index] !== CAPTURE[index]) refuse('invalidStream');
  }
  const view = new DataView(data.buffer, data.byteOffset + offset, data.byteLength - offset);
  if (view.getUint8(4) !== 0) refuse('invalidStream');
  const flags = view.getUint8(5);
  const granule = view.getBigInt64(6, true);
  const checksum = view.getUint32(22, true);
  const segmentCount = view.getUint8(26);
  const tableEnd = offset + PAGE_HEADER_BYTES + segmentCount;
  if (tableEnd > data.byteLength) refuse('invalidStream');
  const segments = Array.from(data.subarray(offset + PAGE_HEADER_BYTES, tableEnd));
  const bodyLength = segments.reduce((sum, segment) => sum + segment, 0);
  const next = tableEnd + bodyLength;
  if (next > data.byteLength) refuse('invalidStream');
  if (oggCrc(data.subarray(offset, next)) !== checksum) refuse('invalidPageChecksum');
  return { flags, granule, segments, body: data.subarray(tableEnd, next), next };
}

function pagePackets(page: Page, carried: Uint8Array[]): { readonly packets: Uint8Array[]; readonly carried: Uint8Array[] } {
  const packets: Uint8Array[] = [];
  let parts = (page.flags & CONTINUED_FLAG) !== 0 ? carried : [];
  let cursor = 0;
  let start = 0;
  for (const segment of page.segments) {
    cursor += segment;
    if (segment < 255) {
      parts = [...parts, page.body.subarray(start, cursor)];
      packets.push(join(parts));
      parts = [];
      start = cursor;
    }
  }
  if (start < cursor) parts = [...parts, page.body.subarray(start, cursor)];
  return { packets, carried: parts };
}

function join(parts: readonly Uint8Array[]): Uint8Array {
  if (parts.length === 1 && parts[0] !== undefined) return parts[0];
  const total = parts.reduce((sum, part) => sum + part.byteLength, 0);
  const output = new Uint8Array(total);
  let offset = 0;
  for (const part of parts) {
    output.set(part, offset);
    offset += part.byteLength;
  }
  return output;
}

function readHead(packet: Uint8Array | undefined): { readonly channels: number; readonly preSkip: number } {
  if (packet === undefined || packet.byteLength < 19 || !startsWith(packet, OPUS_HEAD) || packet[8] !== 1) refuse('invalidHead');
  const channels = packet[9] ?? 0;
  if (channels < 1 || channels > MAX_CHANNELS) refuse('unsupportedChannels');
  const preSkip = (packet[10] ?? 0) | ((packet[11] ?? 0) << 8);
  return { channels, preSkip };
}

export function readOggOpus(data: Uint8Array<ArrayBuffer>): OggOpusTrack {
  const packets: Uint8Array[] = [];
  let carried: Uint8Array[] = [];
  let offset = 0;
  let lastGranule = -1n;
  while (offset < data.byteLength) {
    const page = readPage(data, offset);
    if (page.granule !== -1n) {
      if (page.granule < lastGranule) refuse('granuleOrder');
      lastGranule = page.granule;
    }
    const read = pagePackets(page, carried);
    packets.push(...read.packets);
    carried = read.carried;
    offset = page.next;
  }
  if (carried.length > 0) refuse('invalidStream');
  const head = readHead(packets[0]);
  const tags = packets[1];
  if (tags === undefined || !startsWith(tags, OPUS_TAGS)) refuse('invalidTags');
  let samples = 0;
  const audio = packets.slice(2).map((packet) => {
    const duration = opusPacketSamples(packet);
    const opus = { startMs: Math.max(0, samples - head.preSkip) / SAMPLES_PER_MS, durationMs: duration / SAMPLES_PER_MS, bytes: packet.byteLength };
    samples += duration;
    return opus;
  });
  const total = lastGranule > 0n ? Number(lastGranule) : samples;
  return { channels: head.channels, preSkip: head.preSkip, durationMs: Math.max(0, total - head.preSkip) / SAMPLES_PER_MS, packets: audio };
}
