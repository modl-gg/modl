import { useEffect, useEffectEvent, type RefObject } from 'react';

const WHEEL_SPEED = 0.002;
const PINCH_SPEED = 0.01;
const LINE_PIXELS = 16;

type WheelZoomTrigger = 'always' | 'pinch';

function factorOf(event: WheelEvent): number {
  const pixels = event.deltaMode === WheelEvent.DOM_DELTA_LINE ? event.deltaY * LINE_PIXELS : event.deltaY;
  return Math.exp(-pixels * (event.ctrlKey ? PINCH_SPEED : WHEEL_SPEED));
}

export function useWheelZoom(ref: RefObject<HTMLElement | null>, trigger: WheelZoomTrigger, onZoom: (factor: number, event: WheelEvent) => void): void {
  const onWheel = useEffectEvent((event: WheelEvent) => {
    if (trigger === 'pinch' && !event.ctrlKey) return;
    event.preventDefault();
    onZoom(factorOf(event), event);
  });

  useEffect(() => {
    const element = ref.current;
    if (element === null) return undefined;
    const listener = (event: WheelEvent) => { onWheel(event); };
    element.addEventListener('wheel', listener, { passive: false });
    return () => { element.removeEventListener('wheel', listener); };
  }, [ref]);
}
