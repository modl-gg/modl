import { VoiceTrackRole } from '@proto/modl/v1/voice_pb.ts';
import type { VoiceArchive } from '../../lib/voice-archive.ts';
import { readOggOpus, type OpusPacket } from './ogg-opus.ts';

export type VoiceLaneRole = 'target' | 'reporter' | 'context';

export interface VoiceSpanRange {
  readonly startMs: number;
  readonly endMs: number;
}

export interface VoicePeak {
  readonly startMs: number;
  readonly durationMs: number;
  readonly level: number;
}

export interface VoiceLane {
  readonly index: number;
  readonly speakerName: string;
  readonly role: VoiceLaneRole;
  readonly spans: readonly VoiceSpanRange[];
  readonly peaks: readonly VoicePeak[];
}

const SILENCE_BYTES_PER_MS = 0.4;

function roleOf(role: VoiceTrackRole): VoiceLaneRole {
  switch (role) {
    case VoiceTrackRole.TARGET:
      return 'target';
    case VoiceTrackRole.REPORTER:
      return 'reporter';
    case VoiceTrackRole.UNSPECIFIED:
    case VoiceTrackRole.CONTEXT:
      return 'context';
  }
}

function bytesPerMs(packet: OpusPacket): number {
  return packet.bytes / Math.max(1, packet.durationMs);
}

function peaksOf(track: Uint8Array<ArrayBuffer> | undefined): VoicePeak[] {
  if (track === undefined) return [];
  const packets = readOggOpus(track).packets.filter((packet) => bytesPerMs(packet) > SILENCE_BYTES_PER_MS);
  const loudest = packets.reduce((max, packet) => Math.max(max, bytesPerMs(packet)), 0);
  return packets.map((packet) => ({
    startMs: packet.startMs,
    durationMs: packet.durationMs,
    level: bytesPerMs(packet) / loudest,
  }));
}

export function voiceLanes(archive: VoiceArchive, speakerNames: ReadonlyMap<number, string>): VoiceLane[] {
  return archive.manifest.tracks.map((track, position) => ({
    index: track.index,
    speakerName: speakerNames.get(track.index) ?? '',
    role: roleOf(track.role),
    spans: track.spans.map((span) => ({ startMs: span.startMs, endMs: span.endMs })),
    peaks: peaksOf(archive.tracks[position]),
  }));
}

export function formatClipTime(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  const minutes = Math.floor(total / 60);
  const seconds = total % 60;
  return `${String(minutes)}:${String(seconds).padStart(2, '0')}`;
}
