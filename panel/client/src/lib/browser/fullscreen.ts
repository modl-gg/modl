import { useSyncExternalStore } from 'react';

function subscribeFullscreen(onChange: () => void): () => void {
  document.addEventListener('fullscreenchange', onChange);
  return () => {
    document.removeEventListener('fullscreenchange', onChange);
  };
}

function fullscreenElement(): Element | null {
  return document.fullscreenElement;
}

export function useFullscreenElement(): Element | null {
  return useSyncExternalStore(subscribeFullscreen, fullscreenElement);
}

export function useIsFullscreen(): boolean {
  return useFullscreenElement() !== null;
}

export function fullscreenAvailable(): boolean {
  return 'requestFullscreen' in HTMLElement.prototype && document.fullscreenEnabled;
}
