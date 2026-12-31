import { createContext, use, useState, type ReactNode } from 'react';
import { useLocation } from 'wouter';

const PreviousPathContext = createContext<string | null>(null);

interface Trail {
  current: string;
  previous: string | null;
}

export function PageTrail({ children }: { children: ReactNode }) {
  const [location] = useLocation();
  const [trail, setTrail] = useState<Trail>({ current: location, previous: null });
  if (trail.current !== location) setTrail({ current: location, previous: trail.current });
  return <PreviousPathContext value={trail.previous}>{children}</PreviousPathContext>;
}

export function usePreviousPath(): string | null {
  return use(PreviousPathContext);
}
