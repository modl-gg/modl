import { Suspense, lazy, type ComponentType } from 'react';
import { Route, Switch, useLocation, useSearch } from 'wouter';
import { ReplayDialogHost } from '@/features/replay/ReplayDialogHost';
import { SetupGate } from '@/features/setup/SetupGate';
import { VoiceDialogHost } from '@/features/voice/VoiceDialogHost';
import { PlayerWindowProvider } from '@/features/player/window/PlayerWindowContext';
import { useAuth } from '@/app/session/use-auth';
import { useIsMobile } from '@/lib/browser/use-mobile';
import type { PagePathOf } from '@/app/routes/app-pages';
import { isNavPathActive } from '@/app/routes/nav-active';
import { ProtectedRoute } from '@/app/routes/ProtectedRoute';
import { SETTINGS_ROOT_PATH } from '@/features/settings/settings-access';
import { isConversationAddress } from '@/features/ticket/ticket-view';
import { cn } from '@/lib/utils';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import MobileNavbar from './MobileNavbar';
import { PageLoader } from '@/components/ui/PageLoader';
import { PanelNotices } from './PanelNotices';
import Sidebar from './Sidebar';

const NotFound = lazy(async () => import('@/app/NotFoundPage'));

const PANEL_PAGES: Readonly<Record<PagePathOf<'panel'>, ComponentType>> = {
  '/panel': lazy(async () => import('@/features/dashboard/DashboardPage')),
  '/panel/lookup': lazy(async () => import('@/features/player/LookupPage')),
  '/panel/player/:uuid': lazy(async () => import('@/features/player/profile/PlayerDetailPage')),
  '/panel/tickets': lazy(async () => import('@/features/ticket/list/TicketsPage')),
  '/panel/tickets/:id': lazy(async () => import('@/features/ticket/detail/TicketDetailPage')),
  '/panel/audit': lazy(async () => import('@/features/audit/AuditPage')),
  '/panel/settings/:page?/:item?': lazy(async () => import('@/features/settings/SettingsPage')),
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
  const search = useSearch();
  const isMobile = useIsMobile();
  const showsMobileNav = isMobile && !isConversationAddress(location, search);
  const isSettingsPage = isNavPathActive(SETTINGS_ROOT_PATH, location);

  return (
    <PlayerWindowProvider key={user?.identity ?? SIGNED_OUT_WINDOW_SCOPE}>
      {user !== null && <ReplayDialogHost />}
      {user !== null && <VoiceDialogHost />}
      <div className={cn('flex min-h-dvh bg-background', isMobile && 'flex-col', showsMobileNav && '[--mobile-nav-height:4rem]')}>
        {!isMobile && (
          <ErrorBoundary resetKey={location}>
            <Sidebar showSourceLink={isSettingsPage} />
          </ErrorBoundary>
        )}
        <main className={cn('flex-1 bg-background', isMobile ? 'pb-[calc(var(--mobile-nav-height,0px)+env(safe-area-inset-bottom))]' : 'min-w-0 pl-24')}>
          <PanelRoutes />
        </main>
        {showsMobileNav && (
          <ErrorBoundary resetKey={location}>
            <MobileNavbar />
          </ErrorBoundary>
        )}
      </div>
    </PlayerWindowProvider>
  );
}
