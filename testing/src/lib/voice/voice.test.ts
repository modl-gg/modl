import assert from "node:assert/strict";
import { constants, createDecipheriv, generateKeyPairSync, publicEncrypt } from "node:crypto";
import test from "node:test";
import { lineOf, lineTopologies } from "../server/lines";
import { DEFAULT_LINE, LINE_NAMES, TOPOLOGY_NAMES, VOICE_HOSTS, type LineName, type TopologyName, type UpOptions, type VoiceHost } from "../environment/state";
import { nativeMuteMissing, versionAtLeast, voiceEnvironment, voiceHostUnavailable, voicePluginVersion, voiceProxyArtifacts, voiceServerArtifacts } from "./hosts";
import { configEncryption, encryptAudio, parseConnection, PlasmoClient, PlasmoTcpType, playerAudioBody, playerOfSourceInfo, PROXIMITY_ACTIVATION_ID, udpDatagram, unwrapAesKey } from "./plasmo-client";
import { opusSample, splitLengthPrefixed, VOICE_SAMPLE_NAMES } from "./samples";
import { clientDatagram, decryptSvc, encryptSvc, micBody, parseSecret, readServerDatagram, requestSecretPayload, SvcClient, svcChannel, svcVoiceAddress, SvcPacketType, SVC_PROTOCOL_VERSION, SVC_SECRET_CHANNEL, SVC_UNREAD_CLIENT_CHANNELS } from "./svc-client";
import type { PluginChannelLink } from "../bot/bot";
import { createLogger } from "../log";
import { nameUuid, offlineUuid, uuidText } from "../util";
import { ByteReader, ByteWriter, uuidBytes } from "./wire";

const PLAYER = "b50ad385-829d-3141-a216-7e7d7539ba7f";
const SECRET = Buffer.from("00112233445566778899aabbccddeeff", "hex");

function options(topology: TopologyName, line: LineName, voice: VoiceHost): UpOptions {
  return {
    topology,
    fresh: false,
    presetAdminEmail: null,
    remoteBackend: "jar",
    proxyPacketEvents: true,
    line,
    java: null,
    fabricLoader: null,
    deferSetup: false,
    updateFixture: false,
    realClient: false,
    voice,
  };
}

await test("the byte writer and reader agree on every field kind", () => {
  const written = new ByteWriter()
    .byte(-3)
    .boolean(true)
    .short(-1234)
    .int(0x4e9004e9)
    .long(-9_000_000_000n)
    .varInt(300)
    .uuid(PLAYER)
    .varBytes(Buffer.from([1, 2, 3]))
    .varUtf("grüße")
    .intBytes(Buffer.from([9]))
    .javaUtf("modl")
    .bytes();
  const reader = new ByteReader(written);
  assert.equal(reader.byte(), -3);
  assert.equal(reader.boolean(), true);
  assert.equal(reader.short(), -1234);
  assert.equal(reader.int(), 0x4e9004e9);
  assert.equal(reader.long(), -9_000_000_000n);
  assert.equal(reader.varInt(), 300);
  assert.equal(reader.uuid(), PLAYER);
  assert.deepEqual(reader.varBytes(), Buffer.from([1, 2, 3]));
  assert.equal(reader.varUtf(), "grüße");
  assert.deepEqual(reader.intBytes(), Buffer.from([9]));
  assert.equal(reader.javaUtf(), "modl");
  assert.equal(reader.remaining, 0);
  assert.equal(uuidText(uuidBytes(PLAYER)), PLAYER);
});

await test("a varint of 300 is the two bytes Minecraft writes", () => {
  assert.deepEqual(new ByteWriter().varInt(300).bytes(), Buffer.from([0xac, 0x02]));
});

await test("name based uuids match Java's UUID.nameUUIDFromBytes", () => {
  assert.equal(nameUuid("OfflinePlayer:Notch"), PLAYER);
  assert.equal(offlineUuid("Notch"), PLAYER);
  assert.equal(PROXIMITY_ACTIVATION_ID, "4aec07ba-d109-3345-9a0a-92022a116cd0");
});

await test("Simple Voice Chat channels follow the namespace of the game version", () => {
  assert.equal(svcChannel("secret", true), "voicechat:secret");
  assert.equal(svcChannel("request_secret", false), "vc:request_secret");
  assert.equal(new ByteReader(requestSecretPayload()).int(), SVC_PROTOCOL_VERSION);
});

await test("a Simple Voice Chat secret packet parses its port, player, and voice host", () => {
  const packet = new ByteWriter()
    .raw(SECRET)
    .int(24454)
    .uuid(PLAYER)
    .byte(0)
    .int(1024)
    .double(48)
    .int(1000)
    .boolean(true)
    .varUtf("")
    .boolean(false)
    .bytes();
  const secret = parseSecret(packet);
  assert.deepEqual(secret.secret, SECRET);
  assert.equal(secret.serverPort, 24454);
  assert.equal(secret.playerUuid, PLAYER);
  assert.deepEqual(svcVoiceAddress(secret, "127.0.0.1"), { host: "127.0.0.1", port: 24454 });
  assert.deepEqual(svcVoiceAddress({ ...secret, voiceHost: "25761" }, "127.0.0.1"), { host: "127.0.0.1", port: 25761 });
  assert.deepEqual(svcVoiceAddress({ ...secret, voiceHost: "voice.example:4000" }, "127.0.0.1"), { host: "voice.example", port: 4000 });
});

const CAPTURED_SVC_SECRET = "399bc7b96b7b02bd75c017bd2d20aca900007828acd34ab6d4c330b1bbcbb3b87def2af200000004fb4048000000000000000003e8010001";
const CAPTURED_SVC_AUTHENTICATE_ACK = "ff1da8f321618346a58741e117aa5e4658be0a529c8abef73fb577d147a375";

await test("a secret and an authenticate ack captured from Simple Voice Chat 2.6.28 on Paper decode", () => {
  const secret = parseSecret(Buffer.from(CAPTURED_SVC_SECRET, "hex"));
  assert.deepEqual(secret.secret, Buffer.from("399bc7b96b7b02bd75c017bd2d20aca9", "hex"));
  assert.equal(secret.serverPort, 30760);
  assert.equal(secret.playerUuid, "acd34ab6-d4c3-30b1-bbcb-b3b87def2af2");
  assert.equal(secret.voiceHost, "");
  const ack = readServerDatagram(secret.secret, Buffer.from(CAPTURED_SVC_AUTHENTICATE_ACK, "hex"));
  assert.ok(ack !== null);
  assert.equal(ack.type, SvcPacketType.authenticateAck);
  assert.equal(ack.body.remaining, 0);
});

await test("the Simple Voice Chat client registers every client-bound channel before it asks for a secret, as NeoForge sends only to registered channels", async () => {
  const events: string[] = [];
  const link: PluginChannelLink = {
    username: "SvcRegister",
    uuid: PLAYER,
    minecraftVersion: "26.1",
    host: "127.0.0.1",
    namespacedChannels: true,
    listen: (channel) => events.push(`register ${channel}`),
    send: (channel) => events.push(`send ${channel}`),
  };
  const client = new SvcClient(link, createLogger("svc-register-test"));
  await assert.rejects(client.rejoin(0, 0));
  client.close();
  const firstSend = events.findIndex((event) => event.startsWith("send "));
  const registered = new Set(events.slice(0, firstSend));
  for (const channel of [SVC_SECRET_CHANNEL, ...SVC_UNREAD_CLIENT_CHANNELS]) assert.ok(registered.has(`register voicechat:${channel}`), channel);
  assert.equal(events[firstSend], "send voicechat:request_secret");
});

await test("Simple Voice Chat payloads round trip through AES-GCM and refuse a wrong key", () => {
  const plain = Buffer.from("opus frame");
  const sealed = encryptSvc(SECRET, plain);
  assert.deepEqual(decryptSvc(SECRET, sealed), plain);
  assert.throws(() => decryptSvc(Buffer.alloc(16), sealed));
});

await test("a client mic datagram carries the player and decrypts to the mic packet", () => {
  const frame = Buffer.from([7, 7, 7]);
  const datagram = clientDatagram(PLAYER, SECRET, 1, micBody(frame, 5n, false));
  const reader = new ByteReader(datagram);
  assert.equal(reader.unsignedByte(), 0xff);
  assert.equal(reader.uuid(), PLAYER);
  const body = new ByteReader(decryptSvc(SECRET, reader.varBytes()));
  assert.equal(body.unsignedByte(), 1);
  assert.deepEqual(body.varBytes(), frame);
  assert.equal(body.long(), 5n);
  assert.equal(body.boolean(), false);
});

await test("a server datagram decrypts to its type and body, and other magic bytes are ignored", () => {
  const sealed = encryptSvc(SECRET, Buffer.from([2, 9]));
  const datagram = new ByteWriter().byte(0xff).varBytes(sealed).bytes();
  const packet = readServerDatagram(SECRET, datagram);
  assert.equal(packet?.type, 2);
  assert.equal(packet.body.unsignedByte(), 9);
  assert.equal(readServerDatagram(SECRET, Buffer.from([0x01, 0x00])), null);
});

await test("Plasmo Voice datagrams carry the magic, type, secret, and audio fields", () => {
  const frame = Buffer.from([1, 2]);
  const reader = new ByteReader(udpDatagram(2, PLAYER, playerAudioBody(frame, 3n), 1000));
  assert.equal(reader.int(), 0x4e9004e9);
  assert.equal(reader.byte(), 2);
  assert.equal(reader.uuid(), PLAYER);
  assert.equal(reader.long(), 1000n);
  assert.equal(reader.long(), 3n);
  assert.deepEqual(reader.intBytes(), frame);
  assert.equal(reader.uuid(), PROXIMITY_ACTIVATION_ID);
  assert.equal(reader.short(), 16);
  assert.equal(reader.boolean(), false);
});

await test("a Plasmo Voice config hands the client the AES key wrapped with its public key", () => {
  const keys = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const aes = Buffer.alloc(16, 7);
  const wrapped = publicEncrypt({ key: keys.publicKey, padding: constants.RSA_PKCS1_PADDING }, aes);
  const config = new ByteWriter()
    .uuid(PLAYER)
    .int(48_000)
    .int(1024)
    .boolean(true)
    .javaUtf("opus")
    .int(1)
    .javaUtf("bitrate")
    .javaUtf("-1000")
    .boolean(true)
    .javaUtf("AES/CBC/PKCS5Padding")
    .intBytes(wrapped)
    .bytes();

  const encryption = configEncryption(new ByteReader(config));
  assert.notEqual(encryption, null);
  if (encryption === null) return;
  assert.deepEqual(unwrapAesKey(encryption, keys.privateKey), aes);
});

await test("a Plasmo Voice config without encryption leaves audio plain", () => {
  const config = new ByteWriter().uuid(PLAYER).int(48_000).int(1024).boolean(false).boolean(false).bytes();
  assert.equal(configEncryption(new ByteReader(config)), null);
});

await test("encrypted Plasmo Voice audio is the IV followed by the AES-CBC ciphertext", () => {
  const key = Buffer.alloc(16, 3);
  const iv = Buffer.alloc(16, 9);
  const frame = Buffer.from("opus frame bytes");

  const sealed = encryptAudio(key, frame, iv);

  assert.deepEqual(sealed.subarray(0, 16), iv);
  const decipher = createDecipheriv("aes-128-cbc", key, iv);
  assert.deepEqual(Buffer.concat([decipher.update(sealed.subarray(16)), decipher.final()]), frame);
});

await test("a Plasmo Voice connection on every address points at the game host", () => {
  const packet = new ByteWriter().uuid(PLAYER).javaUtf("0.0.0.0").int(25760).bytes();
  assert.deepEqual(parseConnection(new ByteReader(packet), "127.0.0.1"), { secret: PLAYER, host: "127.0.0.1", port: 25760 });
  const named = new ByteWriter().uuid(PLAYER).javaUtf("voice.example").int(4000).bytes();
  assert.equal(parseConnection(new ByteReader(named), "127.0.0.1").host, "voice.example");
});

interface PlasmoServerStub {
  client: PlasmoClient;
  infosReceived: () => number;
  receive: (packet: ByteWriter) => void;
}

function plasmoServerStub(): PlasmoServerStub {
  const listeners: ((data: Buffer) => void)[] = [];
  let infos = 0;
  const link: PluginChannelLink = {
    username: "PlasmoJoin",
    uuid: PLAYER,
    minecraftVersion: "26.1",
    host: "127.0.0.1",
    namespacedChannels: true,
    listen: (_channel, onMessage) => listeners.push(onMessage),
    send: (_channel, data) => {
      if (data[0] === PlasmoTcpType.playerInfo) infos += 1;
    },
  };
  return {
    client: new PlasmoClient(link, "2.2.1", createLogger("plasmo-join-test")),
    infosReceived: () => infos,
    receive: (packet) => listeners.forEach((listener) => listener(packet.bytes())),
  };
}

const plasmoInfoRequest = (): ByteWriter => new ByteWriter().byte(PlasmoTcpType.playerInfoRequest);
const plasmoConnection = (secret: string): ByteWriter => new ByteWriter().byte(PlasmoTcpType.connection).uuid(secret).javaUtf("127.0.0.1").int(9);
const plasmoConfig = (): ByteWriter => new ByteWriter().byte(PlasmoTcpType.config).uuid(PLAYER).int(48_000).int(1024).boolean(false).boolean(false);

await test("the Plasmo Voice client introduces itself once, when the server asks", async () => {
  const { client, infosReceived, receive } = plasmoServerStub();
  const joined = client.rejoin(0, 2000);
  assert.equal(infosReceived(), 0);
  receive(plasmoInfoRequest());
  receive(plasmoConnection(PLAYER));
  receive(plasmoConfig());
  await joined;
  client.close();
  assert.equal(infosReceived(), 1);
});

await test("a repeated Plasmo Voice connection keeps the client connected, and a new secret needs a new config", async () => {
  const { client, receive } = plasmoServerStub();
  const joined = client.rejoin(0, 2000);
  receive(plasmoConnection(PLAYER));
  receive(plasmoConfig());
  receive(plasmoConnection(PLAYER));
  await joined;
  receive(plasmoConnection(nameUuid("another secret")));
  await assert.rejects(client.rejoin(0, 1), /got no Plasmo Voice config/);
  client.close();
});

await test("a Plasmo Voice player source names the player behind the source", () => {
  const source = "4aec07ba-d109-3345-9a0a-92022a116cd0";
  const info = new ByteWriter()
    .javaUtf("PLAYER")
    .javaUtf("plasmovoice")
    .uuid(source)
    .boolean(false)
    .byte(0)
    .boolean(true)
    .javaUtf("opus")
    .int(1)
    .javaUtf("mode")
    .javaUtf("VOIP")
    .boolean(false)
    .uuid(source)
    .boolean(true)
    .int(360)
    .uuid(PLAYER)
    .bytes();
  assert.deepEqual(playerOfSourceInfo(new ByteReader(info)), { source, player: PLAYER });
  assert.equal(playerOfSourceInfo(new ByteReader(new ByteWriter().javaUtf("STATIC").bytes())), null);
});

await test("length prefixed opus packets split and refuse a cut off file", () => {
  const bytes = Buffer.from([0, 2, 1, 2, 0, 1, 3]);
  assert.deepEqual(splitLengthPrefixed(bytes), [Buffer.from([1, 2]), Buffer.from([3])]);
  assert.throws(() => splitLengthPrefixed(Buffer.from([0, 4, 1])));
  assert.throws(() => splitLengthPrefixed(Buffer.from([0])));
});

await test("every committed voice sample matches its checksum and holds packets", () => {
  for (const name of VOICE_SAMPLE_NAMES) assert.ok(opusSample(name).length > 0, name);
});

await test("versions compare by number, not text", () => {
  assert.ok(versionAtLeast("1.21.11", "1.21"));
  assert.ok(versionAtLeast("26.4", "1.21"));
  assert.ok(!versionAtLeast("1.8.8", "1.21"));
  assert.ok(versionAtLeast("2.10", "2.7"));
  assert.ok(!versionAtLeast("2.6.28", "2.7"));
});

await test("every line and topology either has its voice jars or names why not", () => {
  for (const line of LINE_NAMES) {
    for (const topology of TOPOLOGY_NAMES) {
      if (!lineTopologies(lineOf({ line })).includes(topology)) continue;
      for (const voice of VOICE_HOSTS) {
        const chosen = options(topology, line, voice);
        const refusal = voiceHostUnavailable(chosen);
        if (voice === "none") {
          assert.equal(refusal, null);
          assert.deepEqual(voiceServerArtifacts(chosen), []);
          continue;
        }
        if (refusal !== null) continue;
        assert.equal(voiceServerArtifacts(chosen).length, 1, `${line} ${topology} ${voice}`);
        const proxied = topology === "network" || topology === "network-bungee";
        assert.equal(voiceProxyArtifacts(chosen).length, proxied ? 1 : 0, `${line} ${topology} ${voice}`);
      }
    }
  }
});

await test("Plasmo Voice relays on BungeeCord and needs Minecraft 1.21 on Paper", () => {
  assert.equal(voiceHostUnavailable(options("network-bungee", DEFAULT_LINE, "plasmo")), null);
  assert.match(voiceHostUnavailable(options("remote", "legacy", "plasmo")) ?? "", /1\.21 or newer/);
  assert.equal(voiceHostUnavailable(options("remote", "legacy", "svc")), null);
});

await test("only Plasmo Voice behind a proxy gets the forwarding secret, the same on every server", () => {
  assert.deepEqual(voiceEnvironment(options("standalone", DEFAULT_LINE, "plasmo"), "secret"), {});
  assert.deepEqual(voiceEnvironment(options("network", DEFAULT_LINE, "svc"), "secret"), {});
  const environment = voiceEnvironment(options("network", DEFAULT_LINE, "plasmo"), "secret");
  assert.deepEqual(environment, voiceEnvironment(options("network", DEFAULT_LINE, "plasmo"), "secret"));
  assert.match(Object.values(environment)[0] ?? "", /^[0-9a-f-]{36}$/);
});

await test("a server without voice chat has no voice plugin version", () => {
  assert.equal(voicePluginVersion(options("standalone", DEFAULT_LINE, "none")), null);
});

await test("only Simple Voice Chat 2.7 and newer has a native mute", () => {
  assert.equal(nativeMuteMissing("svc", "2.7.0"), null);
  assert.match(nativeMuteMissing("svc", "2.6.28") ?? "", /^the pinned Simple Voice Chat 2\.6\.28 has no native mute \(setForceMuted arrives in 2\.7\)/);
  assert.equal(nativeMuteMissing("plasmo", "2.7.0"), "native voice mutes are a Simple Voice Chat feature");
  assert.equal(nativeMuteMissing("none", null), "native voice mutes are a Simple Voice Chat feature");
  assert.equal(nativeMuteMissing("svc", null), "native voice mutes are a Simple Voice Chat feature");
});
