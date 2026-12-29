import { useEffect, useEffectEvent, useState } from 'react';

const SEARCH_DELAY_MS = 300;

export interface TicketSearchText {
  readonly text: string;
  readonly type: (text: string) => void;
}

export function useTicketSearchText(appliedSearch: string, apply: (search: string) => void): TicketSearchText {
  const [text, setText] = useState(appliedSearch);
  const [seenSearch, setSeenSearch] = useState(appliedSearch);
  if (appliedSearch !== seenSearch) {
    setSeenSearch(appliedSearch);
    setText(appliedSearch);
  }

  const applyTyped = useEffectEvent(() => { apply(text); });

  useEffect(() => {
    if (text === appliedSearch) return undefined;
    const timer = window.setTimeout(() => { applyTyped(); }, SEARCH_DELAY_MS);
    return () => { window.clearTimeout(timer); };
  }, [appliedSearch, text]);

  const type = (typed: string) => {
    setText(typed);
    if (typed === '' && appliedSearch !== '') apply('');
  };

  return { text, type };
}
