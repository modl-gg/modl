const UUID_PATTERN = /^([0-9a-f]{8})-?([0-9a-f]{4})-?([0-9a-f]{4})-?([0-9a-f]{4})-?([0-9a-f]{12})$/i;
const SEGMENT_BITS = 0x7f;
const CONTINUE_BIT = 0x80;
const MAX_VARINT_BYTES = 5;

export function uuidBytes(uuid: string): Buffer {
  const match = UUID_PATTERN.exec(uuid);
  if (match === null) throw new Error(`'${uuid}' is not a UUID`);
  return Buffer.from(match.slice(1).join(""), "hex");
}

export function uuidText(bytes: Buffer): string {
  const hex = bytes.toString("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20, 32)}`;
}

export class ByteWriter {
  private readonly chunks: Buffer[] = [];

  byte(value: number): this {
    this.chunks.push(Buffer.from([value & 0xff]));
    return this;
  }

  boolean(value: boolean): this {
    return this.byte(value ? 1 : 0);
  }

  short(value: number): this {
    const buffer = Buffer.alloc(2);
    buffer.writeInt16BE(value);
    this.chunks.push(buffer);
    return this;
  }

  int(value: number): this {
    const buffer = Buffer.alloc(4);
    buffer.writeInt32BE(value);
    this.chunks.push(buffer);
    return this;
  }

  long(value: bigint): this {
    const buffer = Buffer.alloc(8);
    buffer.writeBigInt64BE(value);
    this.chunks.push(buffer);
    return this;
  }

  double(value: number): this {
    const buffer = Buffer.alloc(8);
    buffer.writeDoubleBE(value);
    this.chunks.push(buffer);
    return this;
  }

  varInt(value: number): this {
    let remaining = value >>> 0;
    const bytes: number[] = [];
    while (remaining > SEGMENT_BITS) {
      bytes.push((remaining & SEGMENT_BITS) | CONTINUE_BIT);
      remaining >>>= 7;
    }
    bytes.push(remaining);
    this.chunks.push(Buffer.from(bytes));
    return this;
  }

  uuid(value: string): this {
    this.chunks.push(uuidBytes(value));
    return this;
  }

  raw(bytes: Buffer): this {
    this.chunks.push(bytes);
    return this;
  }

  varBytes(bytes: Buffer): this {
    return this.varInt(bytes.length).raw(bytes);
  }

  varUtf(text: string): this {
    return this.varBytes(Buffer.from(text, "utf8"));
  }

  intBytes(bytes: Buffer): this {
    return this.int(bytes.length).raw(bytes);
  }

  javaUtf(text: string): this {
    const bytes = Buffer.from(text, "utf8");
    const length = Buffer.alloc(2);
    length.writeUInt16BE(bytes.length);
    this.chunks.push(length, bytes);
    return this;
  }

  bytes(): Buffer {
    return Buffer.concat(this.chunks);
  }
}

export class ByteReader {
  private offset = 0;
  private readonly buffer: Buffer;

  constructor(buffer: Buffer) {
    this.buffer = buffer;
  }

  get remaining(): number {
    return this.buffer.length - this.offset;
  }

  private take(length: number): Buffer {
    if (length < 0 || this.offset + length > this.buffer.length) throw new Error(`a ${String(length)} byte read passes the end of a ${String(this.buffer.length)} byte packet`);
    const slice = this.buffer.subarray(this.offset, this.offset + length);
    this.offset += length;
    return slice;
  }

  byte(): number {
    return this.take(1).readInt8();
  }

  unsignedByte(): number {
    return this.take(1).readUInt8();
  }

  boolean(): boolean {
    return this.unsignedByte() !== 0;
  }

  short(): number {
    return this.take(2).readInt16BE();
  }

  int(): number {
    return this.take(4).readInt32BE();
  }

  long(): bigint {
    return this.take(8).readBigInt64BE();
  }

  float(): number {
    return this.take(4).readFloatBE();
  }

  double(): number {
    return this.take(8).readDoubleBE();
  }

  varInt(): number {
    let value = 0;
    for (let index = 0; index < MAX_VARINT_BYTES; index += 1) {
      const next = this.unsignedByte();
      value |= (next & SEGMENT_BITS) << (7 * index);
      if ((next & CONTINUE_BIT) === 0) return value;
    }
    throw new Error("a varint runs longer than five bytes");
  }

  uuid(): string {
    return uuidText(this.take(16));
  }

  raw(length: number): Buffer {
    return Buffer.from(this.take(length));
  }

  varBytes(): Buffer {
    return this.raw(this.varInt());
  }

  varUtf(): string {
    return this.varBytes().toString("utf8");
  }

  intBytes(): Buffer {
    return this.raw(this.int());
  }

  javaUtf(): string {
    return this.take(this.take(2).readUInt16BE()).toString("utf8");
  }

  rest(): Buffer {
    return this.raw(this.remaining);
  }
}
