import { Endpoints } from "../../lib/contract/contract";

const KIB = 1024;
const MIB = 1024 * KIB;
const DECLARED_BYTES = 16_000_000;
const UNFINISHED_BYTES = 3_900_000;
const MOST_VALUES_FOR_STRANGERS = 1000;
const UNKNOWN_TICKET = "SUPPORT-1";
const PLAYER = "0f8fad5b-d9cb-469f-a165-70867728950e";
const NESTED_ARRAYS = 50;
const SAMPLE_TEXT = 200;
const LENGTH_DELIMITED = 2;
const START_GROUP = 3;
const END_GROUP = 4;
const UNKNOWN_FIELD = 5000;

export interface Body {
  before: Buffer;
  unit: Buffer;
  units: number;
  after: Buffer;
}

export interface Payload {
  label: string;
  kind: string;
  path: string;
  contentType: string;
  body: Body;
  declaredBytes: number | null;
  limitBytes: number;
  filler: Buffer | null;
}

interface JsonRoute {
  path: string;
  limitBytes: number;
  before: string;
  after: string;
}

interface Shape {
  name: string;
  unit: string;
  last: string;
}

const JSON_ROUTES: readonly JsonRoute[] = [
  { path: Endpoints.publicTickets, limitBytes: MIB, before: '{"type":"support","formData":{"x":[', after: "]}}" },
  { path: `${Endpoints.publicTickets}/${UNKNOWN_TICKET}/submit`, limitBytes: MIB, before: '{"subject":"x","formData":{"x":[', after: "]}}" },
  { path: Endpoints.publicAppeals, limitBytes: MIB, before: `{"punishmentId":"x","playerUuid":"${PLAYER}","additionalData":{"x":[`, after: "]}}" },
  { path: `${Endpoints.publicTickets}/${UNKNOWN_TICKET}/replies`, limitBytes: 256 * KIB, before: '{"content":"x","attachments":[{"x":[', after: "]}]}" },
  { path: `${Endpoints.publicAppeals}/${UNKNOWN_TICKET}/replies`, limitBytes: 256 * KIB, before: '{"content":"x","attachments":[{"x":[', after: "]}]}" },
  { path: Endpoints.publicMediaPresign, limitBytes: 64 * KIB, before: '{"unknown":[', after: "]}" },
];

const NUMBERS: Shape = { name: "numbers", unit: "1,", last: "0" };
const OBJECTS: Shape = { name: "empty objects", unit: "{},", last: "{}" };
const NESTED: Shape = { name: "nested arrays", unit: `${"[".repeat(NESTED_ARRAYS)}${"]".repeat(NESTED_ARRAYS)},`, last: "0" };
const TEXTS: Shape = { name: "texts", unit: `"${"a".repeat(SAMPLE_TEXT)}",`, last: "0" };

function kindOf(shape: string, bytes: number, limitBytes: number): string {
  return bytes > limitBytes ? `${shape} over the limit` : shape;
}

export function repeatedUnit(unit: Buffer, units: number): Body {
  return { before: Buffer.alloc(0), unit, units, after: Buffer.alloc(0) };
}

export function bytesOf({ before, unit, units, after }: Body): number {
  return before.length + unit.length * units + after.length;
}

function jsonPayload(route: JsonRoute, shape: Shape, bytes: number, unfinished: boolean): Payload {
  const room = bytes - route.before.length - route.after.length - shape.last.length;
  const body: Body = {
    before: Buffer.from(route.before),
    unit: Buffer.from(shape.unit),
    units: Math.floor(room / shape.unit.length),
    after: Buffer.from(unfinished ? "" : `${shape.last}${route.after}`),
  };
  const oversized = bytes > route.limitBytes;
  return {
    label: `${shape.name} ${String(Math.round(bytes / KIB))} KB ${route.path}`,
    kind: kindOf(shape.name, bytes, route.limitBytes),
    path: route.path,
    contentType: "application/json",
    body,
    declaredBytes: unfinished ? (oversized ? DECLARED_BYTES : route.limitBytes) : bytesOf(body),
    limitBytes: route.limitBytes,
    filler: unfinished ? Buffer.from(shape.unit) : null,
  };
}

function varint(value: number): Buffer {
  const bytes: number[] = [];
  let rest = value;
  while (rest > 127) {
    bytes.push((rest & 127) | 128);
    rest >>>= 7;
  }
  return Buffer.from([...bytes, rest]);
}

function fieldHeader(number: number, length: number): Buffer {
  return Buffer.concat([varint((number << 3) | LENGTH_DELIMITED), varint(length)]);
}

function field(number: number, content: Buffer): Buffer {
  return Buffer.concat([fieldHeader(number, content.length), content]);
}

function wrapped(number: number, first: Buffer, body: Body): Body {
  const before = Buffer.concat([first, body.before]);
  return { ...body, before: Buffer.concat([fieldHeader(number, bytesOf({ ...body, before })), before]) };
}

function repeated(unit: Buffer, bytes: number): Body {
  return repeatedUnit(unit, Math.floor(bytes / unit.length));
}

function protobufPayload(label: string, path: string, body: Body, limitBytes: number): Payload {
  const bytes = bytesOf(body);
  return { label: `${label} ${String(Math.round(bytes / KIB))} KB ${path}`, kind: kindOf(label, bytes, limitBytes), path, contentType: "application/x-protobuf", body, declaredBytes: bytes, limitBytes, filler: null };
}

function emptyValues(bytes: number): Body {
  const none = Buffer.alloc(0);
  const list = wrapped(6, none, repeated(field(1, none), bytes));
  const entry = wrapped(1, field(1, Buffer.from("x")), wrapped(2, none, list));
  const form = wrapped(10, none, entry);
  return { ...form, before: Buffer.concat([field(1, Buffer.from("support")), form.before]) };
}

function unknownGroups(bytes: number): Body {
  const group = Buffer.concat([varint((UNKNOWN_FIELD << 3) | START_GROUP), Buffer.from([8, 1]), varint((UNKNOWN_FIELD << 3) | END_GROUP)]);
  return repeated(group, bytes);
}

const HEADROOM = 256;

export function unfinishedBodies(): Payload[] {
  return JSON_ROUTES.flatMap((route) => [
    jsonPayload(route, NUMBERS, route.limitBytes - HEADROOM, true),
    jsonPayload(route, TEXTS, route.limitBytes - HEADROOM, true),
    jsonPayload(route, NUMBERS, UNFINISHED_BYTES, true),
  ]);
}

export function chunkedBodies(): Payload[] {
  return unfinishedBodies().map((payload) => ({ ...payload, label: `chunked ${payload.label}`, kind: `chunked ${payload.kind}`, declaredBytes: null }));
}

function wholeJson(shape: Shape): Payload[] {
  return JSON_ROUTES.flatMap((route) => [
    jsonPayload(route, shape, route.limitBytes - HEADROOM, false),
    jsonPayload(route, shape, MOST_VALUES_FOR_STRANGERS * shape.unit.length, false),
    jsonPayload(route, shape, DECLARED_BYTES, false),
  ]);
}

export function numberArrays(): Payload[] {
  return wholeJson(NUMBERS);
}

export function emptyAndNestedObjects(): Payload[] {
  return [...wholeJson(OBJECTS), ...wholeJson(NESTED)];
}

export function protobufBodies(): Payload[] {
  return [MIB - HEADROOM, DECLARED_BYTES].flatMap((bytes) => [
    protobufPayload("empty values", Endpoints.publicTickets, emptyValues(bytes), MIB),
    protobufPayload("unknown groups", Endpoints.publicTickets, unknownGroups(bytes), MIB),
    protobufPayload("unknown groups", `${Endpoints.publicTickets}/${UNKNOWN_TICKET}/submit`, unknownGroups(bytes), MIB),
    protobufPayload("unknown groups", Endpoints.publicAppeals, unknownGroups(bytes), MIB),
  ]);
}

export function everyBody(): Payload[] {
  return [...unfinishedBodies(), ...chunkedBodies(), ...numberArrays(), ...emptyAndNestedObjects(), ...protobufBodies()];
}
