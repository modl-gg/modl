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
  speak(sample: VoiceSampleName, maxFrames?: number): Promise<number>;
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

export async function playFrames(sample: VoiceSampleName, maxFrames: number | undefined, send: (frame: Buffer, sequence: bigint) => void): Promise<number> {
  const frames = opusSample(sample).slice(0, maxFrames);
  const started = Date.now();
  let sequence = 0n;
  for (const frame of frames) {
    send(frame, sequence);
    sequence += 1n;
    const due = started + Number(sequence) * OPUS_FRAME_MS;
    const wait = due - Date.now();
    if (wait > 0) await sleep(wait);
  }
  return frames.length;
}

export async function becomes(condition: () => boolean, timeoutMs: number): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  while (!condition()) {
    if (Date.now() >= deadline) return false;
    await sleep(100);
  }
  return true;
}
