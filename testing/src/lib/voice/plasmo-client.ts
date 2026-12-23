import { constants, createCipheriv, createHash, generateKeyPairSync, privateDecrypt, randomBytes, type KeyObject } from "node:crypto";
import { createSocket, type Socket } from "node:dgram";
import type { PluginChannelLink } from "../bots/bot";
import type { Logger } from "../log";
import { errorMessage } from "../util";
import { becomes, HeardLog, playFrames, type HeardPacket, type VoiceClient } from "./client";
import type { VoiceSampleName } from "./samples";
import { ByteReader, ByteWriter, uuidText } from "./wire";

export const PLASMO_CHANNEL = "plasmo:voice/v2";
export const PLASMO_FLAG_CHANNEL = "plasmo:voice/v2/installed";

const UDP_MAGIC = 0x4e9004e9;
const RSA_BITS = 2048;
const PROXIMITY_DISTANCE = 16;
const RETRY_MS = 1000;
const PING_MS = 1000;
const PLAYER_SOURCE = "PLAYER";
const AES_IV_BYTES = 16;
const AES_ALGORITHM = "AES/CBC/PKCS5Padding";

export const PlasmoTcpType = {
  connection: 1,
  playerInfoRequest: 2,
  config: 3,
  playerInfo: 10,
  playerAudioEnd: 12,
  sourceInfoRequest: 15,
  sourceInfo: 16,
} as const;

export const PlasmoUdpType = {
  ping: 1,
  playerAudio: 2,
  sourceAudio: 3,
} as const;

export function nameUuid(name: string): string {
  const digest = createHash("md5").update(name, "utf8").digest();
  digest.writeUInt8(((digest.readUInt8(6) & 0x0f) | 0x30) & 0xff, 6);
  digest.writeUInt8(((digest.readUInt8(8) & 0x3f) | 0x80) & 0xff, 8);
  return uuidText(digest);
}

export const PROXIMITY_ACTIVATION_ID = nameUuid("proximity_activation");

export function playerInfoPayload(minecraftVersion: string, modVersion: string, publicKey: Buffer): Buffer {
  return new ByteWriter()
    .byte(PlasmoTcpType.playerInfo)
    .boolean(false)
    .boolean(false)
    .javaUtf(minecraftVersion)
    .javaUtf(modVersion)
    .intBytes(publicKey)
    .bytes();
}

export function udpDatagram(type: number, secret: string, body: Buffer, now: number = Date.now()): Buffer {
  return new ByteWriter().int(UDP_MAGIC).byte(type).uuid(secret).long(BigInt(now)).raw(body).bytes();
}

export function playerAudioBody(frame: Buffer, sequence: bigint): Buffer {
  return new ByteWriter().long(sequence).intBytes(frame).uuid(PROXIMITY_ACTIVATION_ID).short(PROXIMITY_DISTANCE).boolean(false).bytes();
}

export interface PlasmoConnection {
  secret: string;
  host: string;
  port: number;
}

export function parseConnection(body: ByteReader, gameHost: string): PlasmoConnection {
  const secret = body.uuid();
  const ip = body.javaUtf();
  const port = body.int();
  const host = ip === "" || ip === "0.0.0.0" ? gameHost : ip;
  return { secret, host, port };
}

export function playerOfSourceInfo(body: ByteReader): { source: string; player: string } | null {
  if (body.javaUtf() !== PLAYER_SOURCE) return null;
  body.javaUtf();
  const source = body.uuid();
  if (body.boolean()) body.javaUtf();
  body.byte();
  if (body.boolean()) {
    body.javaUtf();
    const params = body.int();
    for (let index = 0; index < params; index += 1) {
      body.javaUtf();
      body.javaUtf();
    }
  }
  body.boolean();
  body.uuid();
  body.boolean();
  body.int();
  return { source, player: body.uuid() };
}

export interface PlasmoEncryption {
  algorithm: string;
  keyData: Buffer;
}

export function configEncryption(body: ByteReader): PlasmoEncryption | null {
  body.uuid();
  body.int();
  body.int();
  if (body.boolean()) {
    body.javaUtf();
    const params = body.int();
    for (let index = 0; index < params; index += 1) {
      body.javaUtf();
      body.javaUtf();
    }
  }
  if (!body.boolean()) return null;
  const algorithm = body.javaUtf();
  return { algorithm, keyData: body.intBytes() };
}

export function unwrapAesKey(encryption: PlasmoEncryption, privateKey: KeyObject): Buffer {
  if (encryption.algorithm !== AES_ALGORITHM) throw new Error(`Plasmo Voice offered the unknown encryption ${encryption.algorithm}`);
  return privateDecrypt({ key: privateKey, padding: constants.RSA_PKCS1_PADDING }, encryption.keyData);
}

export function encryptAudio(key: Buffer, frame: Buffer, iv: Buffer = randomBytes(AES_IV_BYTES)): Buffer {
  const cipher = createCipheriv(`aes-${String(key.length * 8)}-cbc`, key, iv);
  return Buffer.concat([iv, cipher.update(frame), cipher.final()]);
}

type Phase = "waiting-connection" | "pinging" | "connected" | "closed";

export class PlasmoClient implements VoiceClient {
  private readonly link: PluginChannelLink;
  private readonly logger: Logger;
  private readonly modVersion: string;
  private readonly publicKey: Buffer;
  private readonly privateKey: KeyObject;
  private audioKey: Buffer | null = null;
  private readonly heard = new HeardLog();
  private readonly sources = new Map<string, string>();
  private readonly requested = new Set<string>();
  private phase: Phase = "waiting-connection";
  private connection: PlasmoConnection | null = null;
  private socket: Socket | null = null;
  private pinger: NodeJS.Timeout | null = null;
  private lastProblem: string | null = null;
  private listening = false;
  private connectionAt = 0;
  private configAt = 0;

  constructor(link: PluginChannelLink, modVersion: string, logger: Logger) {
    this.link = link;
    this.modVersion = modVersion;
    this.logger = logger;
    const keys = generateKeyPairSync("rsa", { modulusLength: RSA_BITS });
    this.publicKey = keys.publicKey.export({ type: "spki", format: "der" });
    this.privateKey = keys.privateKey;
  }

  get username(): string {
    return this.link.username;
  }

  get uuid(): string {
    return this.link.uuid;
  }

  async connect(timeoutMs: number): Promise<void> {
    await this.rejoin(0, timeoutMs);
    this.logger.info(`voice ${this.username} connected to Plasmo Voice`);
  }

  async rejoin(since: number, timeoutMs: number): Promise<void> {
    if (this.phase === "closed") throw new Error(`${this.username} closed its Plasmo Voice client`);
    if (!this.listening) {
      this.link.listen(PLASMO_FLAG_CHANNEL, () => undefined);
      this.link.listen(PLASMO_CHANNEL, (data) => this.onTcp(data));
      this.listening = true;
    }
    const deadline = Date.now() + timeoutMs;
    const fresh = (): boolean => this.phase === "connected" && this.configAt >= since;
    while (!fresh() && Date.now() < deadline) {
      if (this.connectionAt < since || this.phase === "waiting-connection") this.sendPlayerInfo();
      await becomes(fresh, RETRY_MS);
    }
    if (fresh()) return;
    if (this.connectionAt < since || this.phase === "waiting-connection") throw new Error(`Plasmo Voice sent ${this.username} no connection packet for mod version ${this.modVersion}`);
    const where = this.connection === null ? "" : ` at ${this.connection.host}:${String(this.connection.port)}/udp`;
    throw new Error(`${this.username} got no Plasmo Voice config after pinging${where}${this.lastProblem === null ? "" : ` (${this.lastProblem})`}`);
  }

  async speak(sample: VoiceSampleName, maxFrames?: number): Promise<number> {
    if (this.phase !== "connected") throw new Error(`${this.username} is not connected to Plasmo Voice`);
    let last = 0n;
    const frames = await playFrames(sample, maxFrames, (frame, sequence) => {
      last = sequence;
      const key = this.audioKey;
      this.sendUdp(PlasmoUdpType.playerAudio, playerAudioBody(key === null ? frame : encryptAudio(key, frame), sequence));
    });
    this.link.send(PLASMO_CHANNEL, new ByteWriter().byte(PlasmoTcpType.playerAudioEnd).long(last).uuid(PROXIMITY_ACTIVATION_ID).short(PROXIMITY_DISTANCE).bytes());
    return frames;
  }

  heardFrom(speaker: string, since: number): HeardPacket[] {
    const sources = [...this.sources].filter(([, player]) => player === speaker).map(([source]) => source);
    return sources.flatMap((source) => this.heard.from(source, since)).map((packet) => ({ ...packet, speaker }));
  }

  close(): void {
    this.phase = "closed";
    if (this.pinger !== null) clearInterval(this.pinger);
    this.pinger = null;
    this.socket?.close();
    this.socket = null;
  }

  private sendPlayerInfo(): void {
    this.link.send(PLASMO_CHANNEL, playerInfoPayload(this.link.minecraftVersion, this.modVersion, this.publicKey));
  }

  private onTcp(data: Buffer): void {
    try {
      const reader = new ByteReader(data);
      const type = reader.unsignedByte();
      if (type === PlasmoTcpType.playerInfoRequest) this.sendPlayerInfo();
      if (type === PlasmoTcpType.connection) this.onConnection(parseConnection(reader, this.link.host));
      if (type === PlasmoTcpType.config && this.phase === "pinging") this.onConfig(reader);
      if (type === PlasmoTcpType.sourceInfo) this.onSourceInfo(reader);
    } catch (error) {
      this.lastProblem = `unreadable Plasmo Voice packet: ${errorMessage(error)}`;
    }
  }

  private onConfig(reader: ByteReader): void {
    const encryption = configEncryption(reader);
    this.audioKey = encryption === null ? null : unwrapAesKey(encryption, this.privateKey);
    this.phase = "connected";
    this.configAt = Date.now();
  }

  private onConnection(connection: PlasmoConnection): void {
    if (this.phase === "closed") return;
    this.connection = connection;
    this.connectionAt = Date.now();
    this.phase = "pinging";
    if (this.socket !== null) return;
    const socket = createSocket("udp4");
    socket.on("message", (datagram) => this.onUdp(datagram));
    socket.on("error", (error) => {
      this.lastProblem = error.message;
    });
    this.socket = socket;
    this.ping();
    this.pinger = setInterval(() => this.ping(), PING_MS);
  }

  private onSourceInfo(reader: ByteReader): void {
    const mapping = playerOfSourceInfo(reader);
    if (mapping !== null) this.sources.set(mapping.source, mapping.player);
  }

  private ping(): void {
    this.sendUdp(PlasmoUdpType.ping, new ByteWriter().long(BigInt(Date.now())).bytes());
  }

  private sendUdp(type: number, body: Buffer): void {
    const connection = this.connection;
    if (connection === null || this.socket === null) return;
    this.socket.send(udpDatagram(type, connection.secret, body), connection.port, connection.host);
  }

  private onUdp(datagram: Buffer): void {
    try {
      const reader = new ByteReader(datagram);
      if (reader.int() !== UDP_MAGIC) return;
      const type = reader.unsignedByte();
      reader.uuid();
      reader.long();
      if (type !== PlasmoUdpType.sourceAudio) return;
      reader.long();
      const frame = reader.intBytes();
      const source = reader.uuid();
      this.heard.record(source, frame.length);
      this.requestSourceInfo(source);
    } catch (error) {
      this.lastProblem = `unreadable Plasmo Voice datagram: ${errorMessage(error)}`;
    }
  }

  private requestSourceInfo(source: string): void {
    if (this.sources.has(source) || this.requested.has(source)) return;
    this.requested.add(source);
    this.link.send(PLASMO_CHANNEL, new ByteWriter().byte(PlasmoTcpType.sourceInfoRequest).uuid(source).bytes());
  }
}
