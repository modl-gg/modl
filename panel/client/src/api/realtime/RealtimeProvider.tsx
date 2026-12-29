import { useEffect, useSyncExternalStore } from 'react';
import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useAuth } from '@/app/session/use-auth';
import { createCoalescingQueue, type CoalescingTimers } from '@/lib/coalescing-queue';
import { readSessionKey, subscribeToSessionKeyChanges } from '@/api/panel-session';
import { RealtimeConnection, type RealtimeSocket, type RealtimeSocketEvents } from '@/api/realtime/realtime-connection';
import { invalidateTargets, type InvalidationTarget } from '@/api/realtime/realtime-invalidation-targets';

const REALTIME_PATH = '/v1/realtime/ws';
const REALTIME_ENABLED = import.meta.env.VITE_REALTIME_ENABLED !== 'false';
const INVALIDATION_WINDOW = { quietMs: 500, maxWaitMs: 2_000 } as const;

const WINDOW_TIMERS: CoalescingTimers = {
  now: () => Date.now(),
  schedule: (run, delayMs) => window.setTimeout(run, delayMs),
  cancel: (handle) => {
    if (typeof handle === 'number') window.clearTimeout(handle);
  },
};

function realtimeAddress({ protocol, host }: Location): string {
  return `${protocol === 'https:' ? 'wss:' : 'ws:'}//${host}${REALTIME_PATH}`;
}

function openSocket(events: RealtimeSocketEvents): RealtimeSocket {
  const socket = new WebSocket(realtimeAddress(window.location));
  socket.binaryType = 'arraybuffer';
  socket.onopen = () => { events.opened(); };
  socket.onmessage = ({ data }: MessageEvent<unknown>) => { events.received(data); };
  socket.onclose = ({ code }) => { events.closed(code); };
  return socket;
}

function followServerChanges(queryClient: QueryClient): () => void {
  const invalidations = createCoalescingQueue<InvalidationTarget>(
    (target) => JSON.stringify(target),
    (targets) => { void invalidateTargets(queryClient, targets); },
    INVALIDATION_WINDOW,
    WINDOW_TIMERS,
  );
  const connection = new RealtimeConnection({
    open: openSocket,
    timers: WINDOW_TIMERS,
    random: Math.random,
    now: Date.now,
    sessionKey: readSessionKey,
    onInvalidated: invalidations.add,
    onResync: () => {
      invalidations.discard();
      void queryClient.invalidateQueries();
    },
  });
  connection.start();
  return () => {
    connection.stop();
    invalidations.flush();
    invalidations.dispose();
  };
}

function noSessionKey(): null {
  return null;
}

export function RealtimeProvider(): null {
  const queryClient = useQueryClient();
  const { user } = useAuth();
  const sessionKey = useSyncExternalStore(subscribeToSessionKeyChanges, readSessionKey, noSessionKey);
  const authKey = user?.secondFactor === 'satisfied' && sessionKey !== null ? `${user.identity}:${sessionKey}` : null;

  useEffect(() => {
    if (!REALTIME_ENABLED || authKey === null) return;
    return followServerChanges(queryClient);
  }, [authKey, queryClient]);

  return null;
}
