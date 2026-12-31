import { readStream } from '@/lib/read-stream.ts';

export class AttachmentTooLargeError extends Error {}

async function openAttachment(url: string, signal: AbortSignal): Promise<ReadableStream<Uint8Array>> {
  const response = await fetch(url, { signal });
  if (!response.ok || response.body === null) throw new Error(`Attachment answered ${response.status}`);
  return response.body;
}

export async function readAttachment(url: string, limit: number, signal: AbortSignal): Promise<Uint8Array<ArrayBuffer>> {
  return readStream(await openAttachment(url, signal), limit, () => new AttachmentTooLargeError('Attachment is too large to preview'));
}

export interface AttachmentStart {
  readonly bytes: Uint8Array;
  readonly truncated: boolean;
}

export async function readAttachmentStart(url: string, limit: number, signal: AbortSignal): Promise<AttachmentStart> {
  const reader = (await openAttachment(url, signal)).getReader();
  const bytes = new Uint8Array(limit);
  let length = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) return { bytes: bytes.subarray(0, length), truncated: false };
    const room = limit - length;
    bytes.set(value.subarray(0, room), length);
    length += Math.min(room, value.byteLength);
    if (value.byteLength > room) {
      await reader.cancel();
      return { bytes, truncated: true };
    }
  }
}
