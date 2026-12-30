import { useEffectEvent, useLayoutEffect, useRef, type SyntheticEvent } from 'react';

export interface InsideHandlers {
  onPointerDownCapture: (event: SyntheticEvent) => void;
  onFocusCapture: (event: SyntheticEvent) => void;
}

export function useOutsideInteraction(onOutside: () => void): InsideHandlers {
  const insideEventsRef = useRef(new WeakSet<Event>());
  const notifyOutside = useEffectEvent(onOutside);

  useLayoutEffect(() => {
    let pressedInside = false;
    const isInside = (event: Event) => insideEventsRef.current.has(event);
    const checkPress = (event: Event) => {
      pressedInside = isInside(event);
      if (!pressedInside) notifyOutside();
    };
    const checkFocus = (event: Event) => {
      if (!pressedInside && !isInside(event)) notifyOutside();
    };
    const forgetPress = () => { pressedInside = false; };
    document.addEventListener('pointerdown', checkPress);
    document.addEventListener('focusin', checkFocus);
    document.addEventListener('keydown', forgetPress, true);
    return () => {
      document.removeEventListener('pointerdown', checkPress);
      document.removeEventListener('focusin', checkFocus);
      document.removeEventListener('keydown', forgetPress, true);
    };
  }, []);

  const remember = (event: SyntheticEvent) => {
    insideEventsRef.current.add(event.nativeEvent);
  };
  return { onPointerDownCapture: remember, onFocusCapture: remember };
}
