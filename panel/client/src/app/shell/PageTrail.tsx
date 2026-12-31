import { createContext, use, useState, type ReactNode } from 'react';
import { useLocation } from 'wouter';
import { latestNavigationKind } from '@/lib/navigation/guarded-location';
import { followTrail, startTrail, type PageTrail } from '@/app/routes/page-trail';

const PageTrailContext = createContext<PageTrail>(startTrail('/'));

export function PageTrailProvider({ children }: { children: ReactNode }) {
  const [location] = useLocation();
  const [trail, setTrail] = useState(() => startTrail(location));
  if (trail.path !== location) setTrail(followTrail(trail, location, latestNavigationKind()));
  return <PageTrailContext value={trail}>{children}</PageTrailContext>;
}

export function usePageTrail(): PageTrail {
  return use(PageTrailContext);
}
