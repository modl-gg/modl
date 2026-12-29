import { readFileSync } from "node:fs";
import { join } from "node:path";
import { create, fromBinary, toBinary } from "@bufbuild/protobuf";
import { VoiceClipManifestSchema, VoiceTrackRole, type VoiceClipManifest } from "@proto/modl/v1/voice_pb";
import { REPO_ROOT } from "../paths";
import { storedZip, type StoredEntry } from "../stored-zip";

const FIXTURE_DIRECTORY = join(REPO_ROOT, "libs", "voice-format", "src", "test", "resources", "gg", "modl", "voice", "format");
const GOLDEN_ARCHIVE = join(FIXTURE_DIRECTORY, "golden-v1.modlvoice");
const GOLDEN_LAYOUT = join(FIXTURE_DIRECTORY, "golden-v1.txt");
const MANIFEST_ENTRY = "clip.binpb";
const ENTRY_LINE = /^entry (\S+) header \d+ data (\d+) size (\d+) crc32 [0-9a-f]+$/;

export interface VoiceSpeaker {
  uuid: string;
  name: string;
}

export interface VoiceClipFixture {
  bytes: Buffer;
  manifest: VoiceClipManifest;
}

function goldenEntries(): StoredEntry[] {
  const archive = readFileSync(GOLDEN_ARCHIVE);
  return readFileSync(GOLDEN_LAYOUT, "utf8").split("\n").flatMap((line) => {
    const match = ENTRY_LINE.exec(line);
    if (match === null) return [];
    const [, name = "", offset = "0", size = "0"] = match;
    const start = Number(offset);
    return [{ name, data: archive.subarray(start, start + Number(size)) }];
  });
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
