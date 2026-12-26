import { sleep } from "../util";
import { OPUS_FRAME_MS, opusSample, type VoiceSampleName } from "./samples";

export interface HeardPacket {
  speaker: string;
  at: number;
  bytes: number;
}

export interface VoiceClient {
  readonly username: string;
  readonly uuid: string;
  connect(timeoutMs: number): Promise<void>;
  rejoin(since: number, timeoutMs: number): Promise<void>;
  speak(sample: VoiceSampleName, maxFrames?: number, signal?: AbortSignal): Promise<number>;
  heardFrom(speaker: string, since: number): HeardPacket[];
  close(): void;
}

const MAX_HEARD = 4000;

export class HeardLog {
  private readonly packets: HeardPacket[] = [];

  record(speaker: string, bytes: number): void {
    this.packets.push({ speaker, at: Date.now(), bytes });
    if (this.packets.length > MAX_HEARD) this.packets.shift();
  }

  from(speaker: string, since: number): HeardPacket[] {
    return this.packets.filter((packet) => packet.speaker === speaker && packet.at >= since);
  }
}

export async function playFrames(sample: VoiceSampleName, maxFrames: number | undefined, send: (frame: Buffer, sequence: bigint) => void, signal?: AbortSignal): Promise<number> {
  const frames = opusSample(sample).slice(0, maxFrames);
  const started = Date.now();
  let sequence = 0n;
  for (const frame of frames) {
    if (signal?.aborted === true) break;
    send(frame, sequence);
    sequence += 1n;
    const due = started + Number(sequence) * OPUS_FRAME_MS;
    const wait = due - Date.now();
    if (wait > 0) await sleep(wait);
  }
  return Number(sequence);
}

export async function speakFrames(voice: Pick<VoiceClient, "speak">, sample: VoiceSampleName, frames: number, signal?: AbortSignal): Promise<number> {
  let spoken = 0;
  while (spoken < frames && signal?.aborted !== true) spoken += await voice.speak(sample, frames - spoken, signal);
  return spoken;
}

export async function becomes(condition: () => boolean, timeoutMs: number): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  while (!condition()) {
    if (Date.now() >= deadline) return false;
    await sleep(100);
  }
  return true;
}
