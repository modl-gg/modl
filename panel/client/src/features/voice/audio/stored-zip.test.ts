import test from 'node:test';
import assert from 'node:assert/strict';
import { localDataOffset, readCentralDirectory, readEndRecord, STORED } from '@/replay-viewer/assets/jar/zip-directory.ts';
import { crc32 } from '@/lib/crc32.ts';
import { storedZip } from './stored-zip.ts';

await test('a stored zip lists every entry with its exact bytes', async () => {
  const clip = new Uint8Array([1, 2, 3, 4, 5]);
  const provenance = new TextEncoder().encode('{"clipId":"clip-1"}');
  const bytes = new Uint8Array(await storedZip([{ name: 'clip.modlvoice', data: clip }, { name: 'provenance.json', data: provenance }]).arrayBuffer());

  const end = readEndRecord(bytes, bytes.length);
  const entries = readCentralDirectory(bytes.subarray(end.directoryOffset, end.directoryOffset + end.directorySize), end.entryCount);

  assert.deepEqual(entries.map((entry) => entry.name), ['clip.modlvoice', 'provenance.json']);
  for (const [entry, expected] of [[entries[0], clip], [entries[1], provenance]] as const) {
    assert.ok(entry !== undefined);
    assert.equal(entry.method, STORED);
    assert.equal(entry.crc32, crc32(expected));
    const start = localDataOffset(bytes, entry.localHeaderOffset);
    assert.deepEqual(bytes.subarray(start, start + entry.compressedSize), expected);
  }
});
