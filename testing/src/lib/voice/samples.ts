import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { HARNESS_ROOT } from "../paths";

export const VOICE_SAMPLE_NAMES = ["probe", "pangram", "pink-noise", "dense-noise"] as const;
export type VoiceSampleName = (typeof VOICE_SAMPLE_NAMES)[number];

export const OPUS_FRAME_MS = 20;

const SAMPLE_DIR = join(HARNESS_ROOT, "fixtures", "voice");
const CHECKSUMS = "SHA256SUMS";
const LENGTH_BYTES = 2;

function expectedChecksum(file: string): string {
  const line = readFileSync(join(SAMPLE_DIR, CHECKSUMS), "utf8").split("\n").find((entry) => entry.trim().endsWith(`  ${file}`));
  const checksum = line?.split(/\s+/)[0];
  if (checksum === undefined || checksum === "") throw new Error(`${CHECKSUMS} has no checksum for ${file}; run npm run fixture:voice`);
  return checksum;
}

export function splitLengthPrefixed(bytes: Buffer): Buffer[] {
  const packets: Buffer[] = [];
  let offset = 0;
  while (offset < bytes.length) {
    if (offset + LENGTH_BYTES > bytes.length) throw new Error(`a packet length at byte ${String(offset)} is cut off`);
    const length = bytes.readUInt16BE(offset);
    offset += LENGTH_BYTES;
    if (length === 0 || offset + length > bytes.length) throw new Error(`the packet at byte ${String(offset - LENGTH_BYTES)} claims ${String(length)} bytes`);
    packets.push(bytes.subarray(offset, offset + length));
    offset += length;
  }
  return packets;
}

function verifiedSample(file: string): Buffer {
  const bytes = readFileSync(join(SAMPLE_DIR, file));
  const actual = createHash("sha256").update(bytes).digest("hex");
  if (actual !== expectedChecksum(file)) throw new Error(`${file} does not match its ${CHECKSUMS} entry; run npm run fixture:voice`);
  return bytes;
}

export function oggSample(name: VoiceSampleName): Buffer {
  return verifiedSample(`${name}.opus`);
}

const loaded = new Map<VoiceSampleName, readonly Buffer[]>();

export function opusSample(name: VoiceSampleName): readonly Buffer[] {
  const cached = loaded.get(name);
  if (cached !== undefined) return cached;
  const packets = splitLengthPrefixed(verifiedSample(`${name}.packets`));
  loaded.set(name, packets);
  return packets;
}
