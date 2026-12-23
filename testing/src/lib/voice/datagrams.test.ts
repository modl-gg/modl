import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { createSocket } from "node:dgram";
import { once } from "node:events";
import { createServer } from "node:net";
import { join } from "node:path";
import test from "node:test";
import { CONTAINER_ASSETS_DIR } from "../paths";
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

await test("the voice relay carries datagrams to the voice port and back over one stream per client", async () => {
  const port = await freePort();
  const voiceServer = createSocket("udp4");
  const sources = new Set<number>();
  voiceServer.on("message", (datagram, from) => {
    sources.add(from.port);
    voiceServer.send(Buffer.concat([Buffer.from("echo:"), datagram]), from.port, from.address);
  });
  voiceServer.bind(port, "127.0.0.1");
  await once(voiceServer, "listening");
  const relay = spawn(process.execPath, [join(CONTAINER_ASSETS_DIR, "voice-relay.mjs")], {
    env: { ...process.env, VOICE_RELAY_PORT: String(port), VOICE_RELAY_TARGET: "127.0.0.1" },
    stdio: ["ignore", "pipe", "inherit"],
  });
  try {
    await once(relay.stdout, "data");
    const heard: string[][] = [[], []];
    const clients = heard.map((received) => new VoiceDatagrams({ message: (datagram) => received.push(datagram.toString()), problem: (text) => assert.fail(text) }));
    clients.forEach((client, index) => {
      client.retarget({ host: "127.0.0.1", port });
      client.send(Buffer.from(`hello ${String(index)}`));
      client.send(Buffer.from(`again ${String(index)}`));
    });
    assert.equal(await becomes(() => heard.every((received) => received.length === 2), 5000), true);
    assert.deepEqual(heard, [["echo:hello 0", "echo:again 0"], ["echo:hello 1", "echo:again 1"]]);
    assert.equal(sources.size, 2);
    clients.forEach((client) => client.close());
  } finally {
    relay.kill();
    voiceServer.close();
  }
});
