import { once } from "node:events";
import { connect } from "node:net";
import { setTimeout as sleep } from "node:timers/promises";
import { gunzipSync } from "node:zlib";

const CONNECT_TIMEOUT_MS = 5000;
const FILLER_EVERY_MS = 2000;
const REOPEN_AFTER_MS = 250;
const FOLLOW_UP_AFTER_MS = 250;
const OPENED_TOGETHER = 50;
const BETWEEN_GROUPS_MS = 25;
const BLOCK_BYTES = 64 * 1024;
const STATUS_LINE = /^HTTP\/1\.1 (\d{3}) /;

const { target, connections, durationMs, bodies, networks, requests, lifeMs } = JSON.parse(gunzipSync(Buffer.from(process.argv[2], "base64")).toString());
process.stdout.write("\n");
const end = Date.now() + durationMs;
const outcomes = new Map();
let turns = 0;
let opened = 0;
let open = 0;
let mostOpen = 0;
let followUpBytes = 0;

function count(outcome) {
  const key = JSON.stringify(outcome);
  outcomes.set(key, (outcomes.get(key) ?? 0) + 1);
}

async function connected() {
  const socket = connect(target);
  socket.on("error", () => socket.destroy());
  try {
    await once(socket, "connect", { signal: AbortSignal.timeout(CONNECT_TIMEOUT_MS) });
    opened++;
    open++;
    mostOpen = Math.max(mostOpen, open);
    socket.once("close", () => open--);
    return socket;
  } catch {
    socket.destroy();
    return null;
  }
}

function* blocksOf({ before, unit, units, after }) {
  yield Buffer.from(before, "base64");
  const one = Buffer.from(unit, "base64");
  const perBlock = Math.max(1, Math.floor(BLOCK_BYTES / one.length));
  const block = Buffer.alloc(perBlock * one.length, one);
  for (let left = units; left > 0; left -= perBlock) yield left >= perBlock ? block : block.subarray(0, left * one.length);
  yield Buffer.from(after, "base64");
}

function write(socket, part, chunked) {
  if (!socket.writable || part.length === 0) return true;
  if (!chunked) return socket.write(part);
  socket.write(`${part.length.toString(16)}\r\n`);
  socket.write(part);
  return socket.write("\r\n");
}

async function writeAll(socket, body, chunked, accepted = () => undefined) {
  const closed = new AbortController();
  const stop = () => closed.abort();
  socket.once("close", stop);
  try {
    for (const part of blocksOf(body)) {
      if (!socket.writable) return;
      if (!write(socket, part, chunked)) await once(socket, "drain", { signal: closed.signal });
      accepted(part.length);
    }
  } catch {
    return;
  } finally {
    socket.off("close", stop);
  }
}

async function statusOf(socket, timeoutMs) {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), timeoutMs);
  const closed = () => stop.abort();
  socket.once("close", closed);
  try {
    const [answer] = await once(socket, "data", { signal: stop.signal });
    return Number(STATUS_LINE.exec(answer.toString("latin1"))?.[1] ?? 0);
  } catch {
    return 0;
  } finally {
    clearTimeout(timer);
    socket.off("close", closed);
  }
}

async function sendBody(index, network) {
  const { head, body, filler, chunked } = bodies[index];
  const socket = await connected();
  if (socket === null) return 0;
  const answer = statusOf(socket, Math.max(1, end - Date.now()));
  socket.write(`${head}X-Forwarded-For: ${network}\r\n\r\n`);
  const sending = writeAll(socket, body, chunked);
  const more = filler === null ? null : Buffer.from(filler, "base64");
  const feeding = more === null ? null : setInterval(() => write(socket, more, chunked), FILLER_EVERY_MS);
  const status = await answer;
  clearInterval(feeding);
  socket.resetAndDestroy();
  await sending;
  return status;
}

async function sendBodies() {
  while (Date.now() < end) {
    const turn = turns++;
    const index = turn % bodies.length;
    count([index, await sendBody(index, networks[turn % networks.length])]);
    await sleep(REOPEN_AFTER_MS);
  }
}

function stopAfterTheFirstChunk(socket, index) {
  let status = 0;
  socket.once("data", (chunk) => {
    socket.pause();
    status = Number(STATUS_LINE.exec(chunk.toString("latin1"))?.[1] ?? 0);
  });
  socket.once("close", () => count([index, status]));
}

async function askWithoutReading(connection) {
  const index = connection % requests.length;
  const { first, then } = requests[index];
  while (Date.now() < end) {
    const socket = await connected();
    if (socket !== null) {
      stopAfterTheFirstChunk(socket, index);
      const closed = new AbortController();
      socket.once("close", () => closed.abort());
      socket.write(Buffer.from(first, "base64"));
      const over = Math.max(1, Math.min(lifeMs, end - Date.now()));
      const following = then === null ? null : setTimeout(() => void writeAll(socket, then, false, (bytes) => (followUpBytes += bytes)), FOLLOW_UP_AFTER_MS);
      await sleep(over, undefined, { signal: closed.signal }).catch(() => undefined);
      clearTimeout(following);
      socket.resetAndDestroy();
    }
    await sleep(REOPEN_AFTER_MS);
  }
}

await Promise.all(Array.from({ length: connections }, async (_, connection) => {
  await sleep(Math.floor(connection / OPENED_TOGETHER) * BETWEEN_GROUPS_MS);
  await (bodies === undefined ? askWithoutReading(connection) : sendBodies());
}));
await sleep(0);
process.stdout.write(JSON.stringify({ opened, mostOpen, followUpBytes, outcomes: [...outcomes].map(([key, times]) => [...JSON.parse(key), times]) }));
