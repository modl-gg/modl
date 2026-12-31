import { useEffect, useEffectEvent, type RefObject } from 'react';
import { ignoresShortcut } from '@/replay-viewer/ui/stage/shortcuts';

export function useStageShortcuts(scope: RefObject<HTMLElement | null>, handle: (key: string, event: KeyboardEvent) => boolean): void {
  const onKeyDown = useEffectEvent((event: Event) => {
    if (!(event instanceof KeyboardEvent) || !(event.target instanceof Element) || event.defaultPrevented) return;
    if (ignoresShortcut(event.target, event.key) || event.ctrlKey || event.metaKey || event.altKey) return;
    const key = event.key.length === 1 ? event.key.toLowerCase() : event.key;
    if (handle(key, event)) event.preventDefault();
  });

  useEffect(() => {
    const element = scope.current;
    if (element === null) return undefined;
    const listener = (event: Event) => { onKeyDown(event); };
    element.addEventListener('keydown', listener);
    return () => { element.removeEventListener('keydown', listener); };
  }, [scope]);
}
