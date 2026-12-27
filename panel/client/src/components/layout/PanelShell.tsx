import { Suspense, lazy, type ComponentType } from 'react';
import { Route, Switch, useLocation } from 'wouter';
import { ReplayDialogHost } from '@/components/replays/ReplayDialogHost';
import { SetupGate } from '@/components/setup/SetupGate';
import { VoiceDialogHost } from '@/components/voice/VoiceDialogHost';
import { PlayerWindowProvider } from '@/contexts/PlayerWindowContext';
import { useAuth } from '@/hooks/use-auth';
import { useIsMobile } from '@/hooks/use-mobile';
import type { PagePathOf } from '@/lib/app-pages';
import { isNavPathActive } from '@/lib/nav-active';
import { ProtectedRoute } from '@/lib/protected-route';
import { SETTINGS_ROOT_PATH } from '@/lib/settings-access';
import { cn } from '@/lib/utils';
import { ErrorBoundary } from './ErrorBoundary';
import MobileNavbar from './MobileNavbar';
import { mobileNavHeight } from './mobile-nav-height';
import { PageLoader } from './PageLoader';
import { PanelNotices } from './PanelNotices';
import Sidebar from './Sidebar';

const NotFound = lazy(async () => import('@/pages/not-found'));

const PANEL_PAGES: Readonly<Record<PagePathOf<'panel'>, ComponentType>> = {
  '/panel': lazy(async () => import('@/pages/home')),
  '/panel/lookup': lazy(async () => import('@/pages/lookup-page')),
  '/panel/player/:uuid': lazy(async () => import('@/pages/player-detail-page')),
  '/panel/tickets': lazy(async () => import('@/pages/tickets')),
  '/panel/tickets/:id': lazy(async () => import('@/pages/ticket-detail')),
  '/panel/audit': lazy(async () => import('@/pages/audit')),
  '/panel/settings/:page?': lazy(async () => import('@/pages/settings')),
};

const SIGNED_OUT_WINDOW_SCOPE = 'signed-out';

function PanelRoutes() {
  const [location] = useLocation();
  return (
    <ErrorBoundary resetKey={location}>
      <Suspense fallback={<PageLoader />}>
        <SetupGate>
          <PanelNotices />
          <Switch>
            {Object.entries(PANEL_PAGES).map(([path, component]) => <ProtectedRoute key={path} path={path} component={component} />)}
            <Route component={NotFound} />
          </Switch>
        </SetupGate>
      </Suspense>
    </ErrorBoundary>
  );
}

export default function PanelShell() {
  const { user } = useAuth();
  const [location] = useLocation();
  const isMobile = useIsMobile();
  const isSettingsPage = isNavPathActive(SETTINGS_ROOT_PATH, location);

  return (
    <PlayerWindowProvider key={user?.identity ?? SIGNED_OUT_WINDOW_SCOPE}>
      {user !== null && <ReplayDialogHost />}
      {user !== null && <VoiceDialogHost />}
      <div className={cn('flex min-h-dvh bg-background', isMobile && `flex-col ${mobileNavHeight(isSettingsPage)}`)}>
        {!isMobile && (
          <ErrorBoundary resetKey={location}>
            <Sidebar showSourceLink={isSettingsPage} />
          </ErrorBoundary>
        )}
        <main className={cn('flex-1 bg-background', isMobile ? 'pb-[calc(var(--mobile-nav-height)+env(safe-area-inset-bottom))]' : 'min-w-0 pl-24')}>
          <PanelRoutes />
        </main>
        {isMobile && (
          <ErrorBoundary resetKey={location}>
            <MobileNavbar showSourceLink={isSettingsPage} />
          </ErrorBoundary>
        )}
      </div>
    </PlayerWindowProvider>
  );
}
