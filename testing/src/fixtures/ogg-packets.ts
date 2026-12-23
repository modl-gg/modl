const CAPTURE = "OggS";
const HEADER_BYTES = 27;
const SEGMENT_COUNT_OFFSET = 26;
const CONTINUED_SEGMENT = 255;
const OPUS_HEAD = "OpusHead";
const OPUS_TAGS = "OpusTags";
const MAX_PACKET_BYTES = 0xffff;

function pagePackets(ogg: Buffer, offset: number, pending: Buffer[], packets: Buffer[]): number {
  if (ogg.toString("latin1", offset, offset + CAPTURE.length) !== CAPTURE) throw new Error(`no Ogg page at byte ${String(offset)}`);
  if (offset + HEADER_BYTES > ogg.length) throw new Error("truncated Ogg page header");
  const segments = ogg.readUInt8(offset + SEGMENT_COUNT_OFFSET);
  const lacingStart = offset + HEADER_BYTES;
  let cursor = lacingStart + segments;
  for (let index = 0; index < segments; index += 1) {
    const length = ogg.readUInt8(lacingStart + index);
    if (cursor + length > ogg.length) throw new Error("truncated Ogg page body");
    pending.push(ogg.subarray(cursor, cursor + length));
    cursor += length;
    if (length < CONTINUED_SEGMENT) {
      packets.push(Buffer.concat(pending));
      pending.length = 0;
    }
  }
  return cursor;
}

function isHeader(packet: Buffer): boolean {
  const magic = packet.toString("latin1", 0, OPUS_HEAD.length);
  return magic === OPUS_HEAD || magic === OPUS_TAGS;
}

export function opusPackets(ogg: Buffer): Buffer[] {
  const packets: Buffer[] = [];
  const pending: Buffer[] = [];
  let offset = 0;
  while (offset < ogg.length) offset = pagePackets(ogg, offset, pending, packets);
  if (pending.length > 0) throw new Error("the last Ogg packet is not finished");
  const [head] = packets;
  if (head?.toString("latin1", 0, OPUS_HEAD.length) !== OPUS_HEAD) throw new Error("not an Ogg Opus stream");
  return packets.filter((packet) => !isHeader(packet));
}

export function lengthPrefixed(packets: readonly Buffer[]): Buffer {
  const parts: Buffer[] = [];
  for (const packet of packets) {
    if (packet.length > MAX_PACKET_BYTES) throw new Error(`an Opus packet of ${String(packet.length)} bytes does not fit a u16 length`);
    const length = Buffer.alloc(2);
    length.writeUInt16BE(packet.length);
    parts.push(length, packet);
  }
  return Buffer.concat(parts);
}
