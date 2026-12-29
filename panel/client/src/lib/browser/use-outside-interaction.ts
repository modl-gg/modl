import { useEffect, useEffectEvent, useRef, type SyntheticEvent } from 'react';

export interface InsideHandlers {
  onPointerDownCapture: (event: SyntheticEvent) => void;
  onFocusCapture: (event: SyntheticEvent) => void;
}

export function useOutsideInteraction(onOutside: () => void): InsideHandlers {
  const insideEventsRef = useRef(new WeakSet<Event>());
  const notifyOutside = useEffectEvent(onOutside);

  useEffect(() => {
    const check = (event: Event) => {
      if (!insideEventsRef.current.has(event)) notifyOutside();
    };
    document.addEventListener('pointerdown', check);
    document.addEventListener('focusin', check);
    return () => {
      document.removeEventListener('pointerdown', check);
      document.removeEventListener('focusin', check);
    };
  }, []);

  const remember = (event: SyntheticEvent) => {
    insideEventsRef.current.add(event.nativeEvent);
  };
  return { onPointerDownCapture: remember, onFocusCapture: remember };
}
