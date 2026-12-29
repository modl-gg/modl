import { crc32 } from '@/lib/crc32.ts';

export interface StoredZipEntry {
  readonly name: string;
  readonly data: Uint8Array<ArrayBuffer>;
}

const LOCAL_HEADER = 0x04034b50;
const CENTRAL_HEADER = 0x02014b50;
const END_OF_DIRECTORY = 0x06054b50;
const LOCAL_HEADER_BYTES = 30;
const CENTRAL_HEADER_BYTES = 46;
const END_BYTES = 22;
const VERSION_STORED = 20;
const UTF8_NAMES = 0x0800;

interface PlacedEntry {
  readonly name: Uint8Array;
  readonly data: Uint8Array<ArrayBuffer>;
  readonly crc: number;
  readonly offset: number;
}

function writeLocal(view: DataView, target: Uint8Array, entry: PlacedEntry): void {
  const at = entry.offset;
  view.setUint32(at, LOCAL_HEADER, true);
  view.setUint16(at + 4, VERSION_STORED, true);
  view.setUint16(at + 6, UTF8_NAMES, true);
  view.setUint32(at + 14, entry.crc, true);
  view.setUint32(at + 18, entry.data.length, true);
  view.setUint32(at + 22, entry.data.length, true);
  view.setUint16(at + 26, entry.name.length, true);
  target.set(entry.name, at + LOCAL_HEADER_BYTES);
  target.set(entry.data, at + LOCAL_HEADER_BYTES + entry.name.length);
}

function writeCentral(view: DataView, target: Uint8Array, entry: PlacedEntry, at: number): number {
  view.setUint32(at, CENTRAL_HEADER, true);
  view.setUint16(at + 4, VERSION_STORED, true);
  view.setUint16(at + 6, VERSION_STORED, true);
  view.setUint16(at + 8, UTF8_NAMES, true);
  view.setUint32(at + 16, entry.crc, true);
  view.setUint32(at + 20, entry.data.length, true);
  view.setUint32(at + 24, entry.data.length, true);
  view.setUint16(at + 28, entry.name.length, true);
  view.setUint32(at + 42, entry.offset, true);
  target.set(entry.name, at + CENTRAL_HEADER_BYTES);
  return at + CENTRAL_HEADER_BYTES + entry.name.length;
}

export function storedZip(entries: readonly StoredZipEntry[]): Blob {
  const encoder = new TextEncoder();
  let offset = 0;
  const placed = entries.map((entry): PlacedEntry => {
    const name = encoder.encode(entry.name);
    const result = { name, data: entry.data, crc: crc32(entry.data), offset };
    offset += LOCAL_HEADER_BYTES + name.length + entry.data.length;
    return result;
  });
  const directoryStart = offset;
  const directoryBytes = placed.reduce((sum, entry) => sum + CENTRAL_HEADER_BYTES + entry.name.length, 0);
  const buffer = new ArrayBuffer(directoryStart + directoryBytes + END_BYTES);
  const target = new Uint8Array(buffer);
  const view = new DataView(buffer);
  placed.forEach((entry) => { writeLocal(view, target, entry); });
  let at = directoryStart;
  for (const entry of placed) at = writeCentral(view, target, entry, at);
  view.setUint32(at, END_OF_DIRECTORY, true);
  view.setUint16(at + 8, placed.length, true);
  view.setUint16(at + 10, placed.length, true);
  view.setUint32(at + 12, directoryBytes, true);
  view.setUint32(at + 16, directoryStart, true);
  return new Blob([buffer], { type: 'application/zip' });
}
