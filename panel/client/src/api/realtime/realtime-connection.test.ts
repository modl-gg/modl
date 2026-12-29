import test from 'node:test';
import assert from 'node:assert/strict';
import { create, fromBinary, toBinary, type MessageInitShape } from '@bufbuild/protobuf';
import {
  PanelInvalidatedEventSchema,
  PanelResource,
  RealtimeCloseCode,
  RealtimeEnvelopeSchema,
  ReconnectAction,
} from '@proto/modl/v1/realtime_pb.ts';

import { RealtimeConnection, type RealtimeSocket, type RealtimeSocketEvents } from './realtime-connection.ts';
import { panelResourceTargets } from './realtime-resources.ts';

type Payload = NonNullable<MessageInitShape<typeof RealtimeEnvelopeSchema>['payload']>;

const HELLO: Payload = { case: 'serverHello', value: {} };
const HEARTBEAT: Payload = { case: 'heartbeat', value: {} };
const UNKNOWN_RESOURCE_EVENT = Uint8Array.of(0x08, 0x8f, 0x4e);
const TICKETS_CHANGED: Payload = { case: 'panelInvalidated', value: { resource: PanelResource.TICKETS } };
const HALF_SECOND_OF_JITTER = 500;

class FakeSocket implements RealtimeSocket {
  readyState = 0;
  closedWith: number | undefined;
  wasClosed = false;
  readonly sent: string[] = [];
  private readonly events: RealtimeSocketEvents;

  constructor(events: RealtimeSocketEvents) {
    this.events = events;
  }

  send(data: Uint8Array<ArrayBuffer>): void {
    this.sent.push(String(fromBinary(RealtimeEnvelopeSchema, data).payload.case));
  }

  close(code?: number): void {
    this.wasClosed = true;
    this.closedWith = code;
    this.readyState = 2;
  }

  accept(): void {
    this.readyState = 1;
    this.events.opened();
  }

  receive(payload: Payload, eventId = ''): void {
    const bytes = toBinary(RealtimeEnvelopeSchema, create(RealtimeEnvelopeSchema, { eventId, payload }));
    this.events.received(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
  }

  receiveRaw(frame: unknown): void {
    this.events.received(frame);
  }

  end(code: number): void {
    this.readyState = 3;
    this.events.closed(code);
  }
}

class FakeWorld {
  readonly sockets: FakeSocket[] = [];
  readonly invalidated: unknown[] = [];
  resyncs = 0;
  readonly connection: RealtimeConnection;
  private time = 0;
  private nextHandle = 0;
  private readonly tasks = new Map<number, { readonly at: number; readonly run: () => void }>();

  constructor() {
    this.connection = new RealtimeConnection({
      open: (events) => {
        const socket = new FakeSocket(events);
        this.sockets.push(socket);
        return socket;
      },
      timers: {
        schedule: (run, delayMs) => {
          this.nextHandle += 1;
          this.tasks.set(this.nextHandle, { at: this.time + delayMs, run });
          return this.nextHandle;
        },
        cancel: (handle) => {
          if (typeof handle === 'number') this.tasks.delete(handle);
        },
      },
      random: () => 0.5,
      now: () => this.time,
      sessionKey: () => 'key',
      onInvalidated: (targets) => { this.invalidated.push(targets); },
      onResync: () => { this.resyncs += 1; },
    });
    this.connection.start();
  }

  latest(): FakeSocket {
    const socket = this.sockets.at(-1);
    assert.ok(socket !== undefined);
    return socket;
  }

  welcome(): FakeSocket {
    const socket = this.latest();
    socket.accept();
    socket.receive(HELLO);
    return socket;
  }

  advance(ms: number): void {
    const end = this.time + ms;
    for (;;) {
      const due = [...this.tasks].filter(([, { at }]) => at <= end).sort(([, left], [, right]) => left.at - right.at)[0];
      if (due === undefined) break;
      const [handle, { at, run }] = due;
      this.tasks.delete(handle);
      this.time = at;
      run();
    }
    this.time = end;
  }

  assertReconnectsAfter(delayMs: number): void {
    const before = this.sockets.length;
    this.advance(delayMs - 1);
    assert.equal(this.sockets.length, before);
    this.advance(1);
    assert.equal(this.sockets.length, before + 1);
  }
}

await test('a connection that is refused again and again is retried with growing pauses', () => {
  const world = new FakeWorld();
  for (const delayMs of [1_000, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000]) {
    world.latest().end(1006);
    world.assertReconnectsAfter(delayMs + HALF_SECOND_OF_JITTER);
  }
});

await test('a hello alone does not shorten the pauses, the first frame after it does', () => {
  const world = new FakeWorld();
  world.latest().end(1006);
  world.assertReconnectsAfter(1_500);
  world.welcome().end(1006);
  world.assertReconnectsAfter(2_500);
  const socket = world.welcome();
  socket.receive(HEARTBEAT);
  socket.end(1006);
  world.assertReconnectsAfter(1_500);
});

await test('the pause that the server advises is used once and is limited', () => {
  const world = new FakeWorld();
  const socket = world.welcome();
  socket.receive({ case: 'reconnectAdvice', value: { action: ReconnectAction.RECONNECT, retryAfterMs: 10_000 } });
  socket.end(RealtimeCloseCode.DEPLOY_DRAIN);
  world.assertReconnectsAfter(10_500);

  const second = world.welcome();
  second.receive({ case: 'reconnectAdvice', value: { action: ReconnectAction.RECONNECT, retryAfterMs: 3_600_000 } });
  second.end(RealtimeCloseCode.DEPLOY_DRAIN);
  world.assertReconnectsAfter(60_500);
});

await test('a close code that ends the session ends the connection', () => {
  for (const code of [
    RealtimeCloseCode.AUTHENTICATION_FAILED,
    RealtimeCloseCode.SESSION_ENDED,
    RealtimeCloseCode.UNSUPPORTED_PROTOCOL,
    RealtimeCloseCode.PROTOCOL_VIOLATION,
    RealtimeCloseCode.DISABLED,
  ]) {
    const world = new FakeWorld();
    world.welcome().end(code);
    world.advance(3_600_000);
    assert.equal(world.sockets.length, 1);
  }
});

await test('the first hello of a clean start loads nothing again', () => {
  const world = new FakeWorld();
  assert.deepEqual(world.welcome().sent, ['clientHello']);
  assert.equal(world.resyncs, 0);
});

await test('a hello after a failed first attempt loads everything once', () => {
  const world = new FakeWorld();
  world.latest().end(1006);
  world.advance(1_500);
  const socket = world.welcome();
  assert.equal(world.resyncs, 1);
  socket.receive(HELLO);
  assert.equal(world.resyncs, 1);
});

await test('a change that arrives before the hello is applied', () => {
  const world = new FakeWorld();
  world.latest().accept();
  world.latest().receive(TICKETS_CHANGED);
  assert.deepEqual(world.invalidated, [panelResourceTargets(PanelResource.TICKETS)]);
});

await test('advice to load again does so without a new connection', () => {
  const world = new FakeWorld();
  world.welcome().receive({ case: 'reconnectAdvice', value: { action: ReconnectAction.RESYNC } });
  assert.equal(world.resyncs, 1);
  assert.equal(world.sockets.length, 1);
});

await test('an event that is delivered twice is applied once and is not answered', () => {
  const world = new FakeWorld();
  const socket = world.welcome();
  socket.receive(TICKETS_CHANGED, 'event-1');
  socket.receive(TICKETS_CHANGED, 'event-1');
  socket.receive(TICKETS_CHANGED, 'event-2');
  assert.equal(world.invalidated.length, 2);
  assert.deepEqual(socket.sent, ['clientHello']);
});

await test('a silent connection is replaced once, whatever its late close says', () => {
  const world = new FakeWorld();
  const silent = world.welcome();
  world.advance(60_000);
  assert.deepEqual(silent.sent, ['clientHello', 'heartbeat', 'heartbeat']);
  assert.equal(silent.wasClosed, false);
  world.advance(30_000);
  assert.equal(silent.closedWith, RealtimeCloseCode.HEARTBEAT_TIMEOUT);
  world.advance(1_500);
  assert.equal(world.sockets.length, 2);
  silent.end(1006);
  world.welcome();
  world.advance(20_000);
  assert.equal(world.sockets.length, 2);
  assert.equal(world.resyncs, 1);
});

await test('a connection that still receives frames stays open', () => {
  const world = new FakeWorld();
  const socket = world.welcome();
  for (let received = 0; received < 20; received += 1) {
    world.advance(25_000);
    socket.receive(HEARTBEAT);
  }
  assert.equal(world.sockets.length, 1);
  assert.equal(socket.wasClosed, false);
});

await test('a frame that cannot be read closes with a code that browsers accept', () => {
  for (const frame of ['text', new Uint8Array([0xff, 0xff, 0xff]).buffer]) {
    const world = new FakeWorld();
    const socket = world.welcome();
    socket.receiveRaw(frame);
    const code = socket.closedWith;
    assert.ok(code !== undefined && code >= 3_000 && code <= 4_999);
    assert.equal(code, RealtimeCloseCode.MALFORMED_FRAME);
    world.assertReconnectsAfter(1_500);
  }
});

await test('a change of something this build does not know leaves the connection open', () => {
  const world = new FakeWorld();
  const socket = world.welcome();
  socket.receive({ case: 'panelInvalidated', value: fromBinary(PanelInvalidatedEventSchema, UNKNOWN_RESOURCE_EVENT) });
  assert.equal(socket.wasClosed, false);
  assert.deepEqual(world.invalidated, [[]]);
});

await test('a stopped connection stays closed', () => {
  const connected = new FakeWorld();
  const socket = connected.welcome();
  connected.connection.stop();
  assert.equal(socket.wasClosed, true);
  socket.receive(TICKETS_CHANGED);
  socket.end(1006);
  connected.advance(3_600_000);
  assert.equal(connected.sockets.length, 1);
  assert.deepEqual(connected.invalidated, []);

  const waiting = new FakeWorld();
  waiting.latest().end(1006);
  waiting.connection.stop();
  waiting.advance(3_600_000);
  assert.equal(waiting.sockets.length, 1);
});
