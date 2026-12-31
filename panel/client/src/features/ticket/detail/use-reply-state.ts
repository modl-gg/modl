import { useMemo, useSyncExternalStore } from 'react';
import { useAuth } from '@/app/session/use-auth';
import type { PanelTicket } from '@/features/ticket/tickets';
import { afterArrival, INITIAL_REPLY_STATE, type ReplyState } from './reply-state';

const states = new Map<string, ReplyState>();
const listeners = new Set<() => void>();

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

function changeState(key: string, change: (state: ReplyState) => ReplyState) {
  const changed = change(states.get(key) ?? INITIAL_REPLY_STATE);
  if (changed.draft === INITIAL_REPLY_STATE.draft && changed.unansweredId === undefined) states.delete(key);
  else states.set(key, changed);
  listeners.forEach((listener) => { listener(); });
}

export function useReplyState({ id, messages }: PanelTicket): [ReplyState, (change: (state: ReplyState) => ReplyState) => void] {
  const { user } = useAuth();
  const key = `${user?.username ?? ''}|${id}`;
  const stored = useSyncExternalStore(subscribe, () => states.get(key) ?? INITIAL_REPLY_STATE);
  const state = useMemo(() => afterArrival(stored, messages), [stored, messages]);
  return [state, (change) => { changeState(key, (current) => change(afterArrival(current, messages))); }];
}
