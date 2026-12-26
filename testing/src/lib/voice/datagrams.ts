import { connect, type Socket } from "node:net";

const LENGTH_BYTES = 2;
const MAX_DATAGRAM_BYTES = 0xffff;

export interface VoiceAddress {
  host: string;
  port: number;
}

export function sameAddress(left: VoiceAddress, right: VoiceAddress): boolean {
  return left.host === right.host && left.port === right.port;
}

export interface DatagramHandlers {
  message(datagram: Buffer): void;
  problem(text: string): void;
}

export interface DatagramChannel {
  send(datagram: Buffer): void;
  close(): void;
}

export function frameDatagram(datagram: Buffer): Buffer {
  if (datagram.length > MAX_DATAGRAM_BYTES) throw new Error(`a ${String(datagram.length)} byte datagram does not fit a voice relay frame`);
  const length = Buffer.alloc(LENGTH_BYTES);
  length.writeUInt16BE(datagram.length);
  return Buffer.concat([length, datagram]);
}

export class DatagramFrames {
  private pending: Buffer = Buffer.alloc(0);

  push(chunk: Buffer): Buffer[] {
    this.pending = Buffer.concat([this.pending, chunk]);
    const datagrams: Buffer[] = [];
    while (this.pending.length >= LENGTH_BYTES) {
      const end = LENGTH_BYTES + this.pending.readUInt16BE(0);
      if (this.pending.length < end) break;
      datagrams.push(Buffer.from(this.pending.subarray(LENGTH_BYTES, end)));
      this.pending = this.pending.subarray(end);
    }
    return datagrams;
  }
}

class RelayedDatagrams implements DatagramChannel {
  private readonly stream: Socket;
  private closing = false;

  constructor(address: VoiceAddress, handlers: DatagramHandlers) {
    const frames = new DatagramFrames();
    this.stream = connect({ host: address.host, port: address.port, noDelay: true });
    this.stream.on("data", (chunk: Buffer) => {
      for (const datagram of frames.push(chunk)) handlers.message(datagram);
    });
    const relay = `voice relay at ${address.host}:${String(address.port)}/tcp`;
    this.stream.on("error", (error) => {
      this.closing = true;
      handlers.problem(`${relay}: ${error.message}`);
    });
    this.stream.on("close", () => {
      if (!this.closing) handlers.problem(`${relay} closed the stream`);
    });
  }

  send(datagram: Buffer): void {
    if (this.stream.writable) this.stream.write(frameDatagram(datagram));
  }

  close(): void {
    this.closing = true;
    this.stream.destroy();
  }
}

export function relayedDatagrams(address: VoiceAddress, handlers: DatagramHandlers): DatagramChannel {
  return new RelayedDatagrams(address, handlers);
}

export type DatagramOpener = (address: VoiceAddress, handlers: DatagramHandlers) => DatagramChannel;

export class VoiceDatagrams {
  private readonly handlers: DatagramHandlers;
  private readonly open: DatagramOpener;
  private address: VoiceAddress | null = null;
  private channel: DatagramChannel | null = null;

  constructor(handlers: DatagramHandlers, open: DatagramOpener = relayedDatagrams) {
    this.handlers = handlers;
    this.open = open;
  }

  get target(): VoiceAddress | null {
    return this.address;
  }

  retarget(address: VoiceAddress): void {
    if (this.address !== null && sameAddress(this.address, address)) return;
    this.address = address;
    this.drop();
  }

  send(datagram: Buffer): void {
    if (this.address === null) return;
    this.channel ??= this.opened(this.address);
    this.channel.send(datagram);
  }

  close(): void {
    this.address = null;
    this.drop();
  }

  private opened(address: VoiceAddress): DatagramChannel {
    const channel = this.open(address, {
      message: (datagram) => this.handlers.message(datagram),
      problem: (text) => {
        if (this.channel === channel) this.drop();
        this.handlers.problem(text);
      },
    });
    return channel;
  }

  private drop(): void {
    this.channel?.close();
    this.channel = null;
  }
}
