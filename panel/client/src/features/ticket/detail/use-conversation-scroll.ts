import { useCallback, useEffect, useRef, useState, type RefCallback } from 'react';

const NEAR_END_PX = 80;

export interface ConversationScroll {
  readonly listRef: RefCallback<HTMLDivElement>;
  readonly notePosition: () => void;
  readonly hasNewMessages: boolean;
  readonly showNewest: () => void;
}

export function useConversationScroll(messageCount: number, newestIsOwn: boolean): ConversationScroll {
  const elementRef = useRef<HTMLDivElement | null>(null);
  const seenCountRef = useRef(messageCount);
  const isAtEndRef = useRef(true);
  const [hasNewMessages, setHasNewMessages] = useState(false);

  const notePosition = useCallback(() => {
    isAtEndRef.current = Math.abs(elementRef.current?.scrollTop ?? 0) <= NEAR_END_PX;
    if (isAtEndRef.current) setHasNewMessages(false);
  }, []);

  const listRef = useCallback((element: HTMLDivElement | null) => {
    elementRef.current = element;
    notePosition();
  }, [notePosition]);

  const showNewest = useCallback(() => {
    setHasNewMessages(false);
    elementRef.current?.scrollTo({ top: 0 });
  }, []);

  useEffect(() => {
    const grew = messageCount > seenCountRef.current;
    seenCountRef.current = messageCount;
    if (!grew) return;
    if (newestIsOwn || isAtEndRef.current) showNewest();
    else setHasNewMessages(true);
  }, [messageCount, newestIsOwn, showNewest]);

  return { listRef, notePosition, hasNewMessages, showNewest };
}
