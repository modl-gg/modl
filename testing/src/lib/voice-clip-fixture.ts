import { readFileSync } from "node:fs";
import { join } from "node:path";
import { crc32 } from "node:zlib";
import { create, fromBinary, toBinary } from "@bufbuild/protobuf";
import { VoiceClipManifestSchema, VoiceTrackRole, type VoiceClipManifest } from "@proto/modl/v1/voice_pb";
import { REPO_ROOT } from "./paths";

const FIXTURE_DIRECTORY = join(REPO_ROOT, "libs", "voice-format", "src", "test", "resources", "gg", "modl", "voice", "format");
const GOLDEN_ARCHIVE = join(FIXTURE_DIRECTORY, "golden-v1.modlvoice");
const GOLDEN_LAYOUT = join(FIXTURE_DIRECTORY, "golden-v1.txt");
const MANIFEST_ENTRY = "clip.binpb";
const ENTRY_LINE = /^entry (\S+) header \d+ data (\d+) size (\d+) crc32 [0-9a-f]+$/;

const LOCAL_SIGNATURE = 0x04034b50;
const CENTRAL_SIGNATURE = 0x02014b50;
const END_SIGNATURE = 0x06054b50;
const LOCAL_HEADER_BYTES = 30;
const CENTRAL_HEADER_BYTES = 46;
const END_BYTES = 22;
const VERSION_NEEDED = 10;
const VERSION_MADE_BY = 20;
const DOS_DATE = (1 << 5) | 1;

export interface VoiceSpeaker {
  uuid: string;
  name: string;
}

export interface VoiceClipFixture {
  bytes: Buffer;
  manifest: VoiceClipManifest;
}

interface ArchiveEntry {
  name: string;
  data: Buffer;
}

function goldenEntries(): ArchiveEntry[] {
  const archive = readFileSync(GOLDEN_ARCHIVE);
  return readFileSync(GOLDEN_LAYOUT, "utf8").split("\n").flatMap((line) => {
    const match = ENTRY_LINE.exec(line);
    if (match === null) return [];
    const [, name = "", offset = "0", size = "0"] = match;
    const start = Number(offset);
    return [{ name, data: archive.subarray(start, start + Number(size)) }];
  });
}

function storedZip(entries: readonly ArchiveEntry[]): Buffer {
  const locals: Buffer[] = [];
  const centrals: Buffer[] = [];
  let offset = 0;
  for (const entry of entries) {
    const name = Buffer.from(entry.name, "utf8");
    const checksum = crc32(entry.data);
    const local = Buffer.alloc(LOCAL_HEADER_BYTES);
    local.writeUInt32LE(LOCAL_SIGNATURE, 0);
    local.writeUInt16LE(VERSION_NEEDED, 4);
    local.writeUInt16LE(DOS_DATE, 12);
    local.writeUInt32LE(checksum, 14);
    local.writeUInt32LE(entry.data.length, 18);
    local.writeUInt32LE(entry.data.length, 22);
    local.writeUInt16LE(name.length, 26);
    const central = Buffer.alloc(CENTRAL_HEADER_BYTES);
    central.writeUInt32LE(CENTRAL_SIGNATURE, 0);
    central.writeUInt16LE(VERSION_MADE_BY, 4);
    central.writeUInt16LE(VERSION_NEEDED, 6);
    central.writeUInt16LE(DOS_DATE, 14);
    central.writeUInt32LE(checksum, 16);
    central.writeUInt32LE(entry.data.length, 20);
    central.writeUInt32LE(entry.data.length, 24);
    central.writeUInt16LE(name.length, 28);
    central.writeUInt32LE(offset, 42);
    locals.push(local, name, entry.data);
    centrals.push(central, name);
    offset += LOCAL_HEADER_BYTES + name.length + entry.data.length;
  }
  const centralBytes = Buffer.concat(centrals);
  const end = Buffer.alloc(END_BYTES);
  end.writeUInt32LE(END_SIGNATURE, 0);
  end.writeUInt16LE(entries.length, 8);
  end.writeUInt16LE(entries.length, 10);
  end.writeUInt32LE(centralBytes.length, 12);
  end.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, centralBytes, end]);
}

export function voiceClipFixture(target: VoiceSpeaker, companion: VoiceSpeaker, startedAtMs: number, serverName: string): VoiceClipFixture {
  const entries = goldenEntries();
  const manifestEntry = entries.find((entry) => entry.name === MANIFEST_ENTRY);
  if (manifestEntry === undefined) throw new Error(`${GOLDEN_LAYOUT} names no ${MANIFEST_ENTRY}`);
  const golden = fromBinary(VoiceClipManifestSchema, manifestEntry.data);
  const manifest = create(VoiceClipManifestSchema, {
    ...golden,
    clipStartedAtMs: BigInt(startedAtMs),
    serverName,
    targetUuid: target.uuid,
    tracks: golden.tracks.map((track) => {
      const speaker = track.role === VoiceTrackRole.TARGET ? target : companion;
      return { ...track, speakerUuid: speaker.uuid, speakerName: speaker.name };
    }),
  });
  const rewritten = entries.map((entry) => entry.name === MANIFEST_ENTRY ? { name: entry.name, data: Buffer.from(toBinary(VoiceClipManifestSchema, manifest)) } : entry);
  return { bytes: storedZip(rewritten), manifest };
}
