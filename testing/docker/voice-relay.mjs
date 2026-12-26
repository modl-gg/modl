import { createSocket } from "node:dgram";
import { lookup } from "node:dns/promises";
import { createServer } from "node:net";

const PORT = Number(process.env.VOICE_RELAY_PORT ?? "");
const TARGET_HOST = process.env.VOICE_RELAY_TARGET ?? "";
const LENGTH_BYTES = 2;
const MAX_DATAGRAM_BYTES = 0xffff;
const READY_LINE = "voice-relay listening";

if (!Number.isInteger(PORT) || PORT <= 0 || TARGET_HOST === "") {
  console.error("voice-relay needs VOICE_RELAY_PORT and VOICE_RELAY_TARGET");
  process.exit(2);
}

function frame(datagram) {
  const length = Buffer.alloc(LENGTH_BYTES);
  length.writeUInt16BE(datagram.length);
  return Buffer.concat([length, datagram]);
}

function forward(stream, address) {
  const socket = createSocket("udp4");
  let pending = Buffer.alloc(0);
  let open = true;
  const close = () => {
    if (!open) return;
    open = false;
    socket.close();
    stream.destroy();
  };
  socket.on("message", (datagram) => {
    if (open && datagram.length <= MAX_DATAGRAM_BYTES) stream.write(frame(datagram));
  });
  socket.on("error", (error) => {
    console.error(`voice-relay udp: ${error.message}`);
    close();
  });
  stream.on("close", close);
  stream.on("data", (chunk) => {
    pending = Buffer.concat([pending, chunk]);
    while (open && pending.length >= LENGTH_BYTES) {
      const length = pending.readUInt16BE(0);
      if (pending.length < LENGTH_BYTES + length) return;
      socket.send(pending.subarray(LENGTH_BYTES, LENGTH_BYTES + length), PORT, address);
      pending = pending.subarray(LENGTH_BYTES + length);
    }
  });
}

async function relay(stream) {
  stream.on("error", () => stream.destroy());
  try {
    const { address } = await lookup(TARGET_HOST, { family: 4 });
    if (!stream.destroyed) forward(stream, address);
  } catch (error) {
    console.error(`voice-relay cannot resolve ${TARGET_HOST}: ${error.message}`);
    stream.destroy();
  }
}

process.on("SIGTERM", () => process.exit(0));

const server = createServer({ noDelay: true }, relay);
server.listen(PORT, "0.0.0.0", () => console.log(`${READY_LINE} on ${String(PORT)}/tcp for ${TARGET_HOST}:${String(PORT)}/udp`));
