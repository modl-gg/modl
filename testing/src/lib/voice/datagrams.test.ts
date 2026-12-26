import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { createSocket } from "node:dgram";
import { once } from "node:events";
import { createServer } from "node:net";
import { join } from "node:path";
import test from "node:test";
import { CONTAINER_ASSETS_DIR } from "../paths";
import { sleep } from "../util";
import { becomes } from "./client";
import { DatagramFrames, frameDatagram, VoiceDatagrams, type DatagramChannel, type DatagramHandlers, type VoiceAddress } from "./datagrams";

await test("relay frames survive any split of the stream", () => {
  const stream = Buffer.concat([frameDatagram(Buffer.from([1, 2, 3])), frameDatagram(Buffer.alloc(0)), frameDatagram(Buffer.alloc(600, 9))]);
  for (let cut = 0; cut <= stream.length; cut += 1) {
    const frames = new DatagramFrames();
    const datagrams = [...frames.push(stream.subarray(0, cut)), ...frames.push(stream.subarray(cut))];
    assert.deepEqual(datagrams, [Buffer.from([1, 2, 3]), Buffer.alloc(0), Buffer.alloc(600, 9)]);
  }
  assert.deepEqual(frameDatagram(Buffer.from([0xaa])), Buffer.from([0, 1, 0xaa]));
  assert.throws(() => frameDatagram(Buffer.alloc(0x10000)));
});

interface Opened {
  address: VoiceAddress;
  handlers: DatagramHandlers;
  sent: Buffer[];
  closed: boolean;
}

function recordingOpener(opened: Opened[]): (address: VoiceAddress, handlers: DatagramHandlers) => DatagramChannel {
  return (address, handlers) => {
    const entry: Opened = { address, handlers, sent: [], closed: false };
    opened.push(entry);
    return {
      send: (datagram) => entry.sent.push(datagram),
      close: () => {
        entry.closed = true;
      },
    };
  };
}

function openedAt(opened: readonly Opened[], index: number): Opened {
  const entry = opened[index];
  assert.ok(entry !== undefined, `relay stream ${String(index)} was never opened`);
  return entry;
}

await test("voice datagrams open one relay stream per target and reopen it after a failure", () => {
  const opened: Opened[] = [];
  const problems: string[] = [];
  const datagrams = new VoiceDatagrams({ message: () => undefined, problem: (text) => problems.push(text) }, recordingOpener(opened));
  datagrams.send(Buffer.from([0]));
  assert.equal(opened.length, 0);
  datagrams.retarget({ host: "127.0.0.1", port: 30760 });
  datagrams.send(Buffer.from([1]));
  datagrams.retarget({ host: "127.0.0.1", port: 30760 });
  datagrams.send(Buffer.from([2]));
  assert.equal(opened.length, 1);
  const first = openedAt(opened, 0);
  assert.deepEqual(first.sent, [Buffer.from([1]), Buffer.from([2])]);
  first.handlers.problem("refused");
  assert.deepEqual(problems, ["refused"]);
  assert.equal(first.closed, true);
  datagrams.send(Buffer.from([3]));
  const second = openedAt(opened, 1);
  datagrams.retarget({ host: "127.0.0.1", port: 30761 });
  assert.equal(second.closed, true);
  datagrams.send(Buffer.from([4]));
  assert.deepEqual(openedAt(opened, 2).address, { host: "127.0.0.1", port: 30761 });
  datagrams.close();
  datagrams.send(Buffer.from([5]));
  assert.equal(opened.length, 3);
});

async function freePort(): Promise<number> {
  const server = createServer();
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  const address = server.address();
  server.close();
  if (address === null || typeof address === "string") throw new Error("no free port");
  return address.port;
}

interface RunningRelay {
  port: number;
  stop(): void;
}

async function startRelay(target: string): Promise<RunningRelay> {
  const port = await freePort();
  const relay = spawn(process.execPath, [join(CONTAINER_ASSETS_DIR, "voice-relay.mjs")], {
    env: { ...process.env, VOICE_RELAY_PORT: String(port), VOICE_RELAY_TARGET: target },
    stdio: ["ignore", "pipe", "inherit"],
  });
  await once(relay.stdout, "data");
  return {
    port,
    stop: () => {
      relay.kill();
    },
  };
}

interface EchoServer {
  sources: Set<number>;
  stop(): void;
}

async function echoVoiceServer(port: number): Promise<EchoServer> {
  const socket = createSocket("udp4");
  const sources = new Set<number>();
  socket.on("message", (datagram, from) => {
    sources.add(from.port);
    socket.send(Buffer.concat([Buffer.from("echo:"), datagram]), from.port, from.address);
  });
  socket.bind(port, "127.0.0.1");
  await once(socket, "listening");
  return {
    sources,
    stop: () => {
      socket.close();
    },
  };
}

await test("the voice relay carries datagrams to the voice port and back over one stream per client", async () => {
  const relay = await startRelay("127.0.0.1");
  const voiceServer = await echoVoiceServer(relay.port);
  try {
    const heard: string[][] = [[], []];
    const clients = heard.map((received) => new VoiceDatagrams({ message: (datagram) => received.push(datagram.toString()), problem: (text) => assert.fail(text) }));
    clients.forEach((client, index) => {
      client.retarget({ host: "127.0.0.1", port: relay.port });
      client.send(Buffer.from(`hello ${String(index)}`));
      client.send(Buffer.from(`again ${String(index)}`));
    });
    assert.equal(await becomes(() => heard.every((received) => received.length === 2), 5000), true);
    assert.deepEqual(heard, [["echo:hello 0", "echo:again 0"], ["echo:hello 1", "echo:again 1"]]);
    assert.equal(voiceServer.sources.size, 2);
    clients.forEach((client) => client.close());
  } finally {
    relay.stop();
    voiceServer.stop();
  }
});

await test("a stream that opened before the voice server listens carries its packets once the server is up", async () => {
  const relay = await startRelay("localhost");
  const heard: string[] = [];
  const client = new VoiceDatagrams({ message: (datagram) => heard.push(datagram.toString()), problem: (text) => assert.fail(text) });
  client.retarget({ host: "127.0.0.1", port: relay.port });
  client.send(Buffer.from("early"));
  await sleep(300);
  const voiceServer = await echoVoiceServer(relay.port);
  try {
    client.send(Buffer.from("late"));
    assert.equal(await becomes(() => heard.includes("echo:late"), 5000), true);
    assert.deepEqual(heard, ["echo:late"]);
  } finally {
    client.close();
    relay.stop();
    voiceServer.stop();
  }
});

await test("a relay that ends the stream is reported once and the next packet opens a new stream", async () => {
  const received: string[] = [];
  let streams = 0;
  const server = createServer((stream) => {
    streams += 1;
    if (streams === 1) {
      stream.resume();
      stream.end();
      return;
    }
    const frames = new DatagramFrames();
    stream.on("data", (chunk: Buffer) => received.push(...frames.push(chunk).map((datagram) => datagram.toString())));
  });
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  const address = server.address();
  assert.ok(address !== null && typeof address !== "string");
  const problems: string[] = [];
  const client = new VoiceDatagrams({ message: () => undefined, problem: (text) => problems.push(text) });
  try {
    client.retarget({ host: "127.0.0.1", port: address.port });
    client.send(Buffer.from("first"));
    assert.equal(await becomes(() => problems.length > 0, 5000), true);
    assert.deepEqual(problems, [`voice relay at 127.0.0.1:${String(address.port)}/tcp closed the stream`]);
    client.send(Buffer.from("second"));
    assert.equal(await becomes(() => received.length > 0, 5000), true);
    assert.deepEqual(received, ["second"]);
    client.close();
    await sleep(200);
    assert.equal(problems.length, 1);
  } finally {
    client.close();
    server.close();
  }
});
