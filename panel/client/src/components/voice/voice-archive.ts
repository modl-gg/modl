import { fromBinary } from '@bufbuild/protobuf';
import { VoiceClipManifestSchema, type VoiceClipManifest } from '@proto/modl/v1/voice_pb.ts';
import { crc32 } from '../../lib/crc32.ts';

export const VOICE_ARCHIVE_LIMITS = {
  maxCompressedBytes: 8_388_608,
  maxManifestBytes: 907_360,
  maxTracks: 16,
} as const;

export const VOICE_ARCHIVE_REFUSALS = {
  truncated: 'archive is truncated',
  tooLarge: 'archive too large',
  centralMismatch: 'central directory does not match local headers',
  compressed: 'compressed entry',
  dataDescriptor: 'data descriptor present',
  duplicate: 'duplicate entry',
  checksum: 'entry checksum mismatch',
  nameOutsideScheme: 'entry name outside the scheme',
  extraField: 'extra field present',
  gap: 'gap between entries',
  invalidManifest: 'invalid manifest',
  leadingBytes: 'leading bytes before first entry',
  manifestNotFirst: 'manifest not first',
  manifestTooLarge: 'manifest too large',
  missingTrack: 'missing track',
  tooManyTracks: 'too many tracks',
  trackCountMismatch: 'track count does not match manifest',
  trailingBytes: 'trailing bytes after central directory',
  unsupportedFlags: 'unsupported entry flags',
  zipComment: 'zip comment present',
  zip64: 'zip64 not supported',
} as const;

export type VoiceArchiveRefusal = keyof typeof VOICE_ARCHIVE_REFUSALS;

export class VoiceArchiveError extends Error {
  readonly refusal: VoiceArchiveRefusal;

  constructor(refusal: VoiceArchiveRefusal) {
    super(VOICE_ARCHIVE_REFUSALS[refusal]);
    this.name = 'VoiceArchiveError';
    this.refusal = refusal;
  }
}

export interface VoiceArchiveEntry {
  readonly name: string;
  readonly headerOffset: number;
  readonly dataOffset: number;
  readonly size: number;
  readonly crc32: number;
}

export interface VoiceArchive {
  readonly manifest: VoiceClipManifest;
  readonly entries: readonly VoiceArchiveEntry[];
  readonly tracks: readonly Uint8Array<ArrayBuffer>[];
}

const MANIFEST_ENTRY = 'clip.binpb';
const TRACK_ENTRY = /^tracks\/(0|[1-9][0-9]?)\.opus$/;
const LOCAL_HEADER = 0x04034b50;
const CENTRAL_HEADER = 0x02014b50;
const END_OF_DIRECTORY = 0x06054b50;
const LOCAL_HEADER_BYTES = 30;
const CENTRAL_HEADER_BYTES = 46;
const END_BYTES = 22;
const DATA_DESCRIPTOR_FLAG = 0x0008;
const ZIP64_MARKER_16 = 0xffff;
const ZIP64_MARKER_32 = 0xffffffff;

function refuse(refusal: VoiceArchiveRefusal): never {
  throw new VoiceArchiveError(refusal);
}

class Bytes {
  readonly data: Uint8Array<ArrayBuffer>;
  private readonly view: DataView;

  constructor(data: Uint8Array<ArrayBuffer>) {
    this.data = data;
    this.view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  }

  u16(offset: number): number {
    if (offset < 0 || offset + 2 > this.data.byteLength) refuse('truncated');
    return this.view.getUint16(offset, true);
  }

  u32(offset: number): number {
    if (offset < 0 || offset + 4 > this.data.byteLength) refuse('truncated');
    return this.view.getUint32(offset, true);
  }

  slice(offset: number, length: number): Uint8Array<ArrayBuffer> {
    if (offset < 0 || length < 0 || offset + length > this.data.byteLength) refuse('truncated');
    return this.data.slice(offset, offset + length);
  }

  text(offset: number, length: number): string {
    const raw = this.slice(offset, length);
    for (const byte of raw) {
      if (byte < 0x20 || byte > 0x7e) refuse('nameOutsideScheme');
    }
    return String.fromCharCode(...raw);
  }
}

interface CentralEntry {
  readonly name: string;
  readonly flags: number;
  readonly method: number;
  readonly crc32: number;
  readonly size: number;
  readonly headerOffset: number;
}

function readEnd(bytes: Bytes): { readonly count: number; readonly directorySize: number; readonly directoryOffset: number } {
  const length = bytes.data.byteLength;
  if (length < END_BYTES) refuse('truncated');
  const end = length - END_BYTES;
  if (bytes.u32(end) !== END_OF_DIRECTORY) {
    const comment = bytes.data.lastIndexOf(0x50, end);
    if (comment >= 0 && comment + 3 < length && bytes.u32(comment) === END_OF_DIRECTORY) refuse('zipComment');
    refuse('truncated');
  }
  if (bytes.u16(end + 20) !== 0) refuse('zipComment');
  const count = bytes.u16(end + 10);
  const directorySize = bytes.u32(end + 12);
  const directoryOffset = bytes.u32(end + 16);
  if (count === ZIP64_MARKER_16 || directorySize === ZIP64_MARKER_32 || directoryOffset === ZIP64_MARKER_32) refuse('zip64');
  if (bytes.u16(end + 4) !== 0 || bytes.u16(end + 6) !== 0 || bytes.u16(end + 8) !== count) refuse('centralMismatch');
  if (directoryOffset + directorySize < end) refuse('trailingBytes');
  if (directoryOffset + directorySize > end) refuse('truncated');
  return { count, directorySize, directoryOffset };
}

function readCentral(bytes: Bytes, offset: number): { readonly entry: CentralEntry; readonly next: number } {
  if (bytes.u32(offset) !== CENTRAL_HEADER) refuse('centralMismatch');
  const flags = bytes.u16(offset + 8);
  const method = bytes.u16(offset + 10);
  const crc = bytes.u32(offset + 16);
  const compressedSize = bytes.u32(offset + 20);
  const size = bytes.u32(offset + 24);
  const nameLength = bytes.u16(offset + 28);
  const extraLength = bytes.u16(offset + 30);
  const commentLength = bytes.u16(offset + 32);
  const headerOffset = bytes.u32(offset + 42);
  if (compressedSize === ZIP64_MARKER_32 || size === ZIP64_MARKER_32 || headerOffset === ZIP64_MARKER_32) refuse('zip64');
  if (extraLength !== 0 || commentLength !== 0) refuse('extraField');
  if (compressedSize !== size) refuse('compressed');
  const name = bytes.text(offset + CENTRAL_HEADER_BYTES, nameLength);
  return { entry: { name, flags, method, crc32: crc, size, headerOffset }, next: offset + CENTRAL_HEADER_BYTES + nameLength };
}

function checkEntry(entry: CentralEntry): void {
  if ((entry.flags & DATA_DESCRIPTOR_FLAG) !== 0) refuse('dataDescriptor');
  if (entry.flags !== 0) refuse('unsupportedFlags');
  if (entry.method !== 0) refuse('compressed');
  if (entry.name !== MANIFEST_ENTRY && !TRACK_ENTRY.test(entry.name)) refuse('nameOutsideScheme');
}

function readLocal(bytes: Bytes, central: CentralEntry): VoiceArchiveEntry {
  const offset = central.headerOffset;
  if (bytes.u32(offset) !== LOCAL_HEADER) refuse('centralMismatch');
  const flags = bytes.u16(offset + 6);
  const method = bytes.u16(offset + 8);
  const crc = bytes.u32(offset + 14);
  const compressedSize = bytes.u32(offset + 18);
  const size = bytes.u32(offset + 22);
  const nameLength = bytes.u16(offset + 26);
  const extraLength = bytes.u16(offset + 28);
  if (extraLength !== 0) refuse('extraField');
  const name = bytes.text(offset + LOCAL_HEADER_BYTES, nameLength);
  if (flags !== central.flags || method !== central.method || crc !== central.crc32 || compressedSize !== central.size
    || size !== central.size || name !== central.name) refuse('centralMismatch');
  const dataOffset = offset + LOCAL_HEADER_BYTES + nameLength;
  const data = bytes.slice(dataOffset, central.size);
  if (crc32(data) !== central.crc32) refuse('checksum');
  return { name, headerOffset: offset, dataOffset, size: central.size, crc32: central.crc32 };
}

function readEntries(bytes: Bytes): VoiceArchiveEntry[] {
  const end = readEnd(bytes);
  if (end.count > VOICE_ARCHIVE_LIMITS.maxTracks + 1) refuse('tooManyTracks');
  const centrals: CentralEntry[] = [];
  let cursor = end.directoryOffset;
  for (let index = 0; index < end.count; index++) {
    const read = readCentral(bytes, cursor);
    checkEntry(read.entry);
    centrals.push(read.entry);
    cursor = read.next;
  }
  if (cursor !== end.directoryOffset + end.directorySize) refuse('centralMismatch');
  const names = new Set<string>();
  const entries: VoiceArchiveEntry[] = [];
  let expectedHeader = 0;
  for (const central of centrals) {
    if (names.has(central.name)) refuse('duplicate');
    names.add(central.name);
    if (central.headerOffset !== expectedHeader) refuse(expectedHeader === 0 ? 'leadingBytes' : 'gap');
    const entry = readLocal(bytes, central);
    entries.push(entry);
    expectedHeader = entry.dataOffset + entry.size;
  }
  if (expectedHeader !== end.directoryOffset) refuse('gap');
  return entries;
}

function readManifest(bytes: Bytes, entry: VoiceArchiveEntry | undefined): VoiceClipManifest {
  if (entry?.name !== MANIFEST_ENTRY) refuse('manifestNotFirst');
  if (entry.size > VOICE_ARCHIVE_LIMITS.maxManifestBytes) refuse('manifestTooLarge');
  try {
    return fromBinary(VoiceClipManifestSchema, bytes.slice(entry.dataOffset, entry.size));
  } catch {
    return refuse('invalidManifest');
  }
}

export function readVoiceArchive(data: Uint8Array<ArrayBuffer>): VoiceArchive {
  if (data.byteLength > VOICE_ARCHIVE_LIMITS.maxCompressedBytes) refuse('tooLarge');
  const bytes = new Bytes(data);
  const entries = readEntries(bytes);
  const manifest = readManifest(bytes, entries[0]);
  const trackEntries = entries.slice(1);
  if (manifest.tracks.length > VOICE_ARCHIVE_LIMITS.maxTracks) refuse('tooManyTracks');
  if (trackEntries.length !== manifest.tracks.length) refuse('trackCountMismatch');
  const tracks = manifest.tracks.map((track) => {
    const entry = trackEntries.find((candidate) => candidate.name === `tracks/${String(track.index)}.opus`);
    if (entry === undefined) return refuse('missingTrack');
    return bytes.slice(entry.dataOffset, entry.size);
  });
  return { manifest, entries, tracks };
}
