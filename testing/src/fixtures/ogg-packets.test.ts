import assert from "node:assert/strict";
import test from "node:test";
import { lengthPrefixed, opusPackets } from "./ogg-packets";

function page(packets: readonly Buffer[], sequence: number): Buffer {
  const lacing: number[] = [];
  for (const packet of packets) {
    let remaining = packet.length;
    while (remaining >= 255) {
      lacing.push(255);
      remaining -= 255;
    }
    lacing.push(remaining);
  }
  const header = Buffer.alloc(27);
  header.write("OggS", 0, "latin1");
  header.writeUInt32LE(sequence, 18);
  header.writeUInt8(lacing.length, 26);
  return Buffer.concat([header, Buffer.from(lacing), ...packets]);
}

const HEAD = Buffer.concat([Buffer.from("OpusHead", "latin1"), Buffer.alloc(11)]);
const TAGS = Buffer.concat([Buffer.from("OpusTags", "latin1"), Buffer.alloc(8)]);

await test("audio packets come out without the Opus headers, a packet longer than one segment included", () => {
  const long = Buffer.alloc(300, 7);
  const short = Buffer.from([1, 2, 3]);
  const ogg = Buffer.concat([page([HEAD], 0), page([TAGS], 1), page([long, short], 2)]);
  assert.deepEqual(opusPackets(ogg), [long, short]);
});

await test("a stream that does not start with OpusHead is refused", () => {
  assert.throws(() => opusPackets(page([Buffer.from([1, 2])], 0)), /not an Ogg Opus stream/u);
});

await test("packets are written with a big-endian u16 length before each one", () => {
  assert.deepEqual(lengthPrefixed([Buffer.from([9]), Buffer.from([4, 5])]), Buffer.from([0, 1, 9, 0, 2, 4, 5]));
});
