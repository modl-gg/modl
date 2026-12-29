import { useCallback, useEffect, useState } from 'react';
import { useLocation, useSearch } from 'wouter';
import { pathWithoutSearchParam, readSearchParam } from '@/lib/navigation/search-param';
import type { TokenLink } from '@/lib/navigation/token-link';

export function useSearchParamRemover(name: string): () => void {
  const search = useSearch();
  const [location, navigate] = useLocation();
  return useCallback(() => {
    navigate(pathWithoutSearchParam(location, search, name), { replace: true });
  }, [location, navigate, name, search]);
}

export function useCapturedSearchParam(name: string): string {
  const search = useSearch();
  const removeFromAddressBar = useSearchParamRemover(name);
  const current = readSearchParam(search, name);
  const [captured, setCaptured] = useState(current);

  if (current && current !== captured) {
    setCaptured(current);
  }

  useEffect(() => {
    if (current) removeFromAddressBar();
  }, [current, removeFromAddressBar]);

  return captured;
}

function removeTokenFromAddress(link: TokenLink): void {
  window.history.replaceState(null, '', link.withoutToken(window.location));
}

export function useCapturedLinkToken(link: TokenLink): string {
  const [captured, setCaptured] = useState(() => link.tokenIn(window.location));

  useEffect(() => {
    if (link.tokenIn(window.location) !== '') removeTokenFromAddress(link);
    const captureNewToken = () => {
      const token = link.tokenIn(window.location);
      if (token === '') return;
      setCaptured(token);
      removeTokenFromAddress(link);
    };
    window.addEventListener('hashchange', captureNewToken);
    return () => { window.removeEventListener('hashchange', captureNewToken); };
  }, [link]);

  return captured;
}
