import { create, fromBinary, toBinary } from '@bufbuild/protobuf';
import {
  ClientHelloSchema,
  ClientKind,
  HeartbeatSchema,
  RealtimeCloseCode,
  RealtimeEnvelopeSchema,
  ReconnectAction,
  type RealtimeEnvelope,
  type ReconnectAdvice,
} from '@proto/modl/v1/realtime_pb.ts';

import type { CoalescingTimers } from '@/lib/coalescing-queue.ts';
import type { InvalidationTarget } from './realtime-invalidation-targets.ts';
import { PANEL_TOPICS, panelResourceTargets } from './realtime-resources.ts';

const PROTOCOL_VERSION = 1;
const HEARTBEAT_INTERVAL_MS = 30_000;
const SILENCE_LIMIT_MS = 75_000;
const FIRST_RECONNECT_DELAY_MS = 1_000;
const MAX_RECONNECT_DELAY_MS = 30_000;
const MAX_ADVISED_RECONNECT_DELAY_MS = 60_000;
const MAX_RECONNECT_JITTER_MS = 1_000;
const RECENT_EVENT_ID_LIMIT = 256;
const SOCKET_OPEN = 1;

const FINAL_CLOSE_CODES: ReadonlySet<number> = new Set<number>([
  RealtimeCloseCode.AUTHENTICATION_FAILED,
  RealtimeCloseCode.SESSION_ENDED,
  RealtimeCloseCode.UNSUPPORTED_PROTOCOL,
  RealtimeCloseCode.PROTOCOL_VIOLATION,
  RealtimeCloseCode.DISABLED,
]);

export type RealtimeTimers = Pick<CoalescingTimers, 'schedule' | 'cancel'>;

export interface RealtimeSocket {
  readonly readyState: number;
  send(data: Uint8Array<ArrayBuffer>): void;
  close(code?: number): void;
}

export interface RealtimeSocketEvents {
  opened(): void;
  received(frame: unknown): void;
  closed(code: number): void;
}

export interface RealtimeConnectionPorts {
  readonly open: (events: RealtimeSocketEvents) => RealtimeSocket;
  readonly timers: RealtimeTimers;
  readonly random: () => number;
  readonly now: () => number;
  readonly sessionKey: () => string | null;
  readonly onInvalidated: (targets: readonly InvalidationTarget[]) => void;
  readonly onResync: () => void;
}

function withJitter(delayMs: number, random: () => number): number {
  return delayMs + Math.floor(random() * Math.min(delayMs, MAX_RECONNECT_JITTER_MS));
}

function backoffMs(attempt: number, random: () => number): number {
  return withJitter(Math.min(MAX_RECONNECT_DELAY_MS, FIRST_RECONNECT_DELAY_MS * 2 ** attempt), random);
}

function advisedDelayMs(retryAfterMs: number, random: () => number): number {
  return withJitter(Math.min(Math.max(retryAfterMs, 1), MAX_ADVISED_RECONNECT_DELAY_MS), random);
}

function envelopeOf(payload: RealtimeEnvelope['payload']): RealtimeEnvelope {
  return create(RealtimeEnvelopeSchema, { protocolVersion: PROTOCOL_VERSION, payload });
}

function clientHello(sessionKey: string | null): RealtimeEnvelope {
  return envelopeOf({
    case: 'clientHello',
    value: create(ClientHelloSchema, {
      clientKind: ClientKind.PANEL,
      protocolVersion: PROTOCOL_VERSION,
      supportedTopics: [...PANEL_TOPICS],
      sessionKey: sessionKey ?? undefined,
    }),
  });
}

function heartbeat(sequence: bigint): RealtimeEnvelope {
  return envelopeOf({ case: 'heartbeat', value: create(HeartbeatSchema, { sequence }) });
}

function decodedFrame(frame: unknown): RealtimeEnvelope | null {
  if (!(frame instanceof ArrayBuffer)) return null;
  try {
    return fromBinary(RealtimeEnvelopeSchema, new Uint8Array(frame));
  } catch {
    return null;
  }
}

export class RealtimeConnection {
  private readonly ports: RealtimeConnectionPorts;
  private readonly recentEventIds: string[] = [];
  private socket: RealtimeSocket | null = null;
  private reconnectTimer: unknown;
  private heartbeatTimer: unknown;
  private heartbeatSequence = 0n;
  private lastFrameAt = 0;
  private greeted = false;
  private missedEvents = false;
  private failedAttempts = 0;
  private advisedRetryAfterMs: number | null = null;

  constructor(ports: RealtimeConnectionPorts) {
    this.ports = ports;
  }

  start(): void {
    this.connect();
  }

  stop(): void {
    this.ports.timers.cancel(this.reconnectTimer);
    const { socket } = this;
    if (socket === null) return;
    this.release(socket);
    socket.close();
  }

  private connect(): void {
    const socket: RealtimeSocket = this.ports.open({
      opened: () => {
        if (this.socket === socket) this.send(socket, clientHello(this.ports.sessionKey()));
      },
      received: (frame) => {
        if (this.socket === socket) this.receive(socket, frame);
      },
      closed: (code) => {
        if (this.release(socket) && !FINAL_CLOSE_CODES.has(code)) this.scheduleReconnect();
      },
    });
    this.socket = socket;
    this.greeted = false;
    this.lastFrameAt = this.ports.now();
    this.scheduleHeartbeat(socket);
  }

  private release(socket: RealtimeSocket): boolean {
    if (this.socket !== socket) return false;
    this.socket = null;
    this.ports.timers.cancel(this.heartbeatTimer);
    return true;
  }

  private abandon(socket: RealtimeSocket, code: RealtimeCloseCode): void {
    this.release(socket);
    socket.close(code);
    this.scheduleReconnect();
  }

  private scheduleReconnect(): void {
    this.missedEvents = true;
    this.reconnectTimer = this.ports.timers.schedule(() => { this.connect(); }, this.takeReconnectDelay());
  }

  private takeReconnectDelay(): number {
    const { advisedRetryAfterMs } = this;
    if (advisedRetryAfterMs !== null) {
      this.advisedRetryAfterMs = null;
      return advisedDelayMs(advisedRetryAfterMs, this.ports.random);
    }
    const delayMs = backoffMs(this.failedAttempts, this.ports.random);
    this.failedAttempts += 1;
    return delayMs;
  }

  private scheduleHeartbeat(socket: RealtimeSocket): void {
    this.heartbeatTimer = this.ports.timers.schedule(() => { this.checkConnection(socket); }, HEARTBEAT_INTERVAL_MS);
  }

  private checkConnection(socket: RealtimeSocket): void {
    if (this.ports.now() - this.lastFrameAt >= SILENCE_LIMIT_MS) {
      this.abandon(socket, RealtimeCloseCode.HEARTBEAT_TIMEOUT);
      return;
    }
    this.heartbeatSequence += 1n;
    this.send(socket, heartbeat(this.heartbeatSequence));
    this.scheduleHeartbeat(socket);
  }

  private send(socket: RealtimeSocket, envelope: RealtimeEnvelope): void {
    if (socket.readyState === SOCKET_OPEN) socket.send(toBinary(RealtimeEnvelopeSchema, envelope));
  }

  private receive(socket: RealtimeSocket, frame: unknown): void {
    this.lastFrameAt = this.ports.now();
    const envelope = decodedFrame(frame);
    if (envelope === null) {
      this.abandon(socket, RealtimeCloseCode.MALFORMED_FRAME);
      return;
    }
    if (this.greeted) this.failedAttempts = 0;
    this.handle(envelope);
  }

  private handle({ eventId, payload }: RealtimeEnvelope): void {
    if (payload.case === 'serverHello') {
      this.welcome();
    } else if (payload.case === 'reconnectAdvice') {
      this.follow(payload.value);
    } else if (payload.case === 'panelInvalidated' && this.isNewEvent(eventId)) {
      this.ports.onInvalidated(panelResourceTargets(payload.value.resource, payload.value.resourceId));
    }
  }

  private welcome(): void {
    this.greeted = true;
    if (!this.missedEvents) return;
    this.missedEvents = false;
    this.ports.onResync();
  }

  private follow(advice: ReconnectAdvice): void {
    if (advice.action === ReconnectAction.RESYNC) this.ports.onResync();
    if (advice.action === ReconnectAction.RECONNECT) this.advisedRetryAfterMs = advice.retryAfterMs ?? null;
  }

  private isNewEvent(eventId: string): boolean {
    if (eventId === '') return true;
    if (this.recentEventIds.includes(eventId)) return false;
    this.recentEventIds.push(eventId);
    if (this.recentEventIds.length > RECENT_EVENT_ID_LIMIT) this.recentEventIds.shift();
    return true;
  }
}
