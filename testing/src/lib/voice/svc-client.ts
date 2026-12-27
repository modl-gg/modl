import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";
import type { PluginChannelLink } from "../bots/bot";
import type { Logger } from "../log";
import { errorMessage } from "../util";
import { becomes, HeardLog, playFrames, type HeardPacket, type VoiceClient } from "./client";
import { VoiceDatagrams, type VoiceAddress } from "./datagrams";
import type { VoiceSampleName } from "./samples";
import { ByteReader, ByteWriter } from "./wire";

export const SVC_PROTOCOL_VERSION = 20;

const MAGIC = 0xff;
const SECRET_BYTES = 16;
const IV_BYTES = 12;
const TAG_BYTES = 16;
const CIPHER = "aes-128-gcm";
const RETRY_MS = 1000;

export const SvcPacketType = {
  mic: 0x1,
  playerSound: 0x2,
  groupSound: 0x3,
  locationSound: 0x4,
  authenticate: 0x5,
  authenticateAck: 0x6,
  ping: 0x7,
  keepAlive: 0x8,
  connectionCheck: 0x9,
  connectionCheckAck: 0xa,
} as const;

export const SVC_SECRET_CHANNEL = "secret";
export const SVC_UNREAD_CLIENT_CHANNELS = ["states", "state", "remove_state", "add_group", "remove_group", "joined_group", "add_category", "remove_category"] as const;

const SOUND_PACKETS: ReadonlySet<number> = new Set([SvcPacketType.playerSound, SvcPacketType.groupSound, SvcPacketType.locationSound]);

export interface SvcSecret {
  secret: Buffer;
  serverPort: number;
  playerUuid: string;
  voiceHost: string;
}

export function svcChannel(name: string, namespaced: boolean): string {
  return `${namespaced ? "voicechat" : "vc"}:${name}`;
}

export function requestSecretPayload(): Buffer {
  return new ByteWriter().int(SVC_PROTOCOL_VERSION).bytes();
}

export function parseSecret(data: Buffer): SvcSecret {
  const reader = new ByteReader(data);
  const secret = reader.raw(SECRET_BYTES);
  const serverPort = reader.int();
  const playerUuid = reader.uuid();
  reader.byte();
  reader.int();
  reader.double();
  reader.int();
  reader.boolean();
  const voiceHost = reader.varUtf();
  return { secret, serverPort, playerUuid, voiceHost };
}

export function encryptSvc(secret: Buffer, plain: Buffer): Buffer {
  const iv = randomBytes(IV_BYTES);
  const cipher = createCipheriv(CIPHER, secret, iv);
  const sealed = Buffer.concat([cipher.update(plain), cipher.final()]);
  return Buffer.concat([iv, sealed, cipher.getAuthTag()]);
}

export function decryptSvc(secret: Buffer, payload: Buffer): Buffer {
  const iv = payload.subarray(0, IV_BYTES);
  const tag = payload.subarray(payload.length - TAG_BYTES);
  const decipher = createDecipheriv(CIPHER, secret, iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(payload.subarray(IV_BYTES, payload.length - TAG_BYTES)), decipher.final()]);
}

export function clientDatagram(playerUuid: string, secret: Buffer, type: number, body: Buffer): Buffer {
  const payload = encryptSvc(secret, Buffer.concat([Buffer.from([type]), body]));
  return new ByteWriter().byte(MAGIC).uuid(playerUuid).varBytes(payload).bytes();
}

export interface SvcServerPacket {
  type: number;
  body: ByteReader;
}

export function readServerDatagram(secret: Buffer, datagram: Buffer): SvcServerPacket | null {
  const reader = new ByteReader(datagram);
  if (reader.unsignedByte() !== MAGIC) return null;
  const plain = new ByteReader(decryptSvc(secret, reader.varBytes()));
  return { type: plain.unsignedByte(), body: plain };
}

export function micBody(frame: Buffer, sequence: bigint, whispering: boolean): Buffer {
  return new ByteWriter().varBytes(frame).long(sequence).boolean(whispering).bytes();
}

export function svcVoiceAddress(secret: SvcSecret, gameHost: string): VoiceAddress {
  const configured = secret.voiceHost.trim();
  if (configured === "") return { host: gameHost, port: secret.serverPort };
  if (/^\d+$/.test(configured)) return { host: gameHost, port: Number(configured) };
  const separator = configured.lastIndexOf(":");
  if (separator > 0 && /^\d+$/.test(configured.slice(separator + 1))) return { host: configured.slice(0, separator), port: Number(configured.slice(separator + 1)) };
  return { host: configured, port: secret.serverPort };
}

type Phase = "waiting-secret" | "authenticating" | "checking" | "connected" | "closed";

export class SvcClient implements VoiceClient {
  private readonly link: PluginChannelLink;
  private readonly logger: Logger;
  private readonly heard = new HeardLog();
  private phase: Phase = "waiting-secret";
  private secret: SvcSecret | null = null;
  private readonly datagrams = new VoiceDatagrams({
    message: (datagram) => this.onDatagram(datagram),
    problem: (text) => {
      this.lastProblem = text;
    },
  });
  private lastProblem: string | null = null;
  private listening = false;
  private secretAt = 0;
  private connectedAt = 0;

  constructor(link: PluginChannelLink, logger: Logger) {
    this.link = link;
    this.logger = logger;
  }

  get username(): string {
    return this.link.username;
  }

  get uuid(): string {
    return this.link.uuid;
  }

  async connect(timeoutMs: number): Promise<void> {
    await this.rejoin(0, timeoutMs);
    this.logger.info(`voice ${this.username} connected to Simple Voice Chat`);
  }

  async rejoin(since: number, timeoutMs: number): Promise<void> {
    if (this.phase === "closed") throw new Error(`${this.username} closed its Simple Voice Chat client`);
    if (!this.listening) {
      for (const channel of SVC_UNREAD_CLIENT_CHANNELS) this.link.listen(svcChannel(channel, this.link.namespacedChannels), () => undefined);
      this.link.listen(svcChannel(SVC_SECRET_CHANNEL, this.link.namespacedChannels), (data) => this.onSecret(data));
      this.listening = true;
    }
    const deadline = Date.now() + timeoutMs;
    const fresh = (): boolean => this.phase === "connected" && this.connectedAt >= since;
    if (fresh()) return;
    do {
      if (this.secretAt < since || this.phase === "waiting-secret") this.link.send(svcChannel("request_secret", this.link.namespacedChannels), requestSecretPayload());
      else this.sendHandshake();
      await becomes(fresh, RETRY_MS);
    } while (!fresh() && Date.now() < deadline);
    if (fresh()) return;
    if (this.secretAt < since || this.phase === "waiting-secret") {
      throw new Error(`Simple Voice Chat sent ${this.username} no secret; the server may not speak compatibility version ${String(SVC_PROTOCOL_VERSION)} (SVC_PROTOCOL_VERSION)`);
    }
    const address = this.datagrams.target;
    const where = address === null ? "" : ` at ${address.host}:${String(address.port)}/udp through the voice relay`;
    throw new Error(`${this.username} did not finish the Simple Voice Chat UDP handshake${where} (${this.phase}${this.lastProblem === null ? "" : `, ${this.lastProblem}`})`);
  }

  async speak(sample: VoiceSampleName, maxFrames?: number, signal?: AbortSignal): Promise<number> {
    if (this.phase !== "connected") throw new Error(`${this.username} is not connected to Simple Voice Chat`);
    return playFrames(sample, maxFrames, (frame, sequence) => this.send(SvcPacketType.mic, micBody(frame, sequence, false)), signal);
  }

  heardFrom(speaker: string, since: number): HeardPacket[] {
    return this.heard.from(speaker, since);
  }

  close(): void {
    this.phase = "closed";
    this.datagrams.close();
  }

  private onSecret(data: Buffer): void {
    try {
      const secret = parseSecret(data);
      if (this.phase === "closed") return;
      this.secret = secret;
      this.datagrams.retarget(svcVoiceAddress(secret, this.link.host));
      this.secretAt = Date.now();
      this.phase = "authenticating";
    } catch (error) {
      this.lastProblem = `unreadable secret packet: ${errorMessage(error)}`;
    }
  }

  private sendHandshake(): void {
    const secret = this.secret;
    if (secret === null) return;
    if (this.phase === "authenticating") this.send(SvcPacketType.authenticate, new ByteWriter().uuid(secret.playerUuid).raw(secret.secret).bytes());
    if (this.phase === "checking") this.send(SvcPacketType.connectionCheck, Buffer.alloc(0));
  }

  private send(type: number, body: Buffer): void {
    const secret = this.secret;
    if (secret === null || this.phase === "closed") return;
    this.datagrams.send(clientDatagram(secret.playerUuid, secret.secret, type, body));
  }

  private onDatagram(datagram: Buffer): void {
    const secret = this.secret;
    if (secret === null) return;
    let packet: SvcServerPacket | null;
    try {
      packet = readServerDatagram(secret.secret, datagram);
    } catch (error) {
      this.lastProblem = `undecryptable datagram: ${errorMessage(error)}`;
      return;
    }
    if (packet === null) return;
    this.onPacket(packet);
  }

  private onPacket(packet: SvcServerPacket): void {
    switch (packet.type) {
      case SvcPacketType.authenticateAck:
        if (this.phase === "authenticating") this.phase = "checking";
        this.sendHandshake();
        return;
      case SvcPacketType.connectionCheckAck:
        if (this.phase === "checking") {
          this.phase = "connected";
          this.connectedAt = Date.now();
        }
        return;
      case SvcPacketType.keepAlive:
        this.send(SvcPacketType.keepAlive, Buffer.alloc(0));
        return;
      case SvcPacketType.ping:
        this.send(SvcPacketType.ping, packet.body.rest());
        return;
      default:
        if (!SOUND_PACKETS.has(packet.type)) return;
        packet.body.uuid();
        this.heard.record(packet.body.uuid(), packet.body.remaining);
    }
  }
}
