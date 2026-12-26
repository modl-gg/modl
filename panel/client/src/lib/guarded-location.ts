import { useCallback, useEffectEvent, useLayoutEffect, useRef } from 'react';
import { navigate, useBrowserLocation } from 'wouter/use-browser-location';
import { navigationGuard } from './navigation-guard';

const PATH_ONLY: readonly string[] = [];

const guardedNavigate: typeof navigate = (to, options) => {
  if (navigationGuard.intercept(to.toString(), window.location.href)) return;
  navigate(to, options);
};

export function useGuardedBrowserLocation(options?: Parameters<typeof useBrowserLocation>[0]): [string, typeof navigate] {
  const [location] = useBrowserLocation(options);
  return [location, guardedNavigate];
}

export function installHistoryGuard(): void {
  window.addEventListener('popstate', () => {
    const restored = navigationGuard.restoreTarget(window.location.href);
    if (restored !== null) window.history.pushState(restored.state, '', restored.path);
  });
}

export function navigationAllowed(target: string): boolean {
  return !navigationGuard.intercept(target, window.location.href);
}

export function useNavigationBlocker(active: boolean, onBlocked: (release: () => void) => void, searchParams: readonly string[] = PATH_ONLY): () => void {
  const notifyBlocked = useEffectEvent(onBlocked);
  const releaseBlock = useRef<(() => void) | null>(null);
  const release = useCallback(() => {
    releaseBlock.current?.();
    releaseBlock.current = null;
  }, []);

  useLayoutEffect(() => {
    if (!active) return undefined;
    const deactivate = navigationGuard.activate({
      path: `${window.location.pathname}${window.location.search}`,
      state: window.history.state,
      searchParams,
      onBlocked: () => { notifyBlocked(release); },
    });
    const confirmUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault();
    };
    window.addEventListener('beforeunload', confirmUnload);
    releaseBlock.current = () => {
      deactivate();
      window.removeEventListener('beforeunload', confirmUnload);
    };
    return release;
  }, [active, release, searchParams]);

  return release;
}
