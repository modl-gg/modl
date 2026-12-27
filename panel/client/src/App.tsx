import { Suspense, lazy, type ComponentType } from "react";
import { Switch, Route, Redirect, useLocation } from "wouter";
import { useTranslation } from "react-i18next";
import { noop } from "@tanstack/react-query";
import { Toaster } from "@/components/ui/toaster";
import { TooltipProvider } from "@/components/ui/tooltip";
import { AuthProvider, useAuth } from "@/hooks/use-auth";
import { AuthRoute } from "@/lib/protected-route";
import { useDocumentTitle } from "@/hooks/use-document-title";
import { useHomepageEnabled, usePublicSettings } from "@/hooks/use-public-settings";
import { useLanguagePreference } from "@/hooks/use-language-preference";
import { ErrorBoundary } from "@/components/layout/ErrorBoundary";
import { PageLoader } from "@/components/layout/PageLoader";
import { PublicMain } from "@/components/layout/PublicMain";
import { LoadingSpinner } from "@/components/ui/loading-spinner";
import { Button } from "@/components/ui/button";
import {
  needsSecondFactorGate,
  needsSignedInProfile,
  reachableWithoutSettings,
  type PagePath,
  type PagePathOf,
} from "@/lib/app-pages";
import { routeBranch } from "@/lib/route-branch";

const loadPanelShell = async () => import("@/components/layout/PanelShell");
const PanelShell = lazy(loadPanelShell);
if (window.location.pathname.startsWith("/panel")) void loadPanelShell().catch(noop);

const SecondFactorGate = lazy(async () => ({ default: (await import("@/components/auth/SecondFactorGate")).SecondFactorGate }));
const RealtimeProvider = lazy(async () => ({ default: (await import("@/hooks/use-realtime")).RealtimeProvider }));
const NotFound = lazy(async () => import("@/pages/not-found"));
const AuthPage = lazy(async () => import("@/pages/auth-page"));
const SetupPage = lazy(async () => import("@/pages/SetupPage"));
const SubmitTicketPage = lazy(async () => import("@/pages/submit-ticket"));

const STANDALONE_PAGES: Readonly<Record<PagePathOf<"standalone">, ComponentType>> = {
  "/auth": AuthPage,
  "/panel/auth": AuthPage,
  "/auth/link": lazy(async () => import("@/pages/AuthLinkPage")),
  "/setup": SetupPage,
  "/setup/:step": SetupPage,
  "/appeal": lazy(async () => import("@/pages/appeals")),
  "/submit-ticket": SubmitTicketPage,
  "/submit-ticket/:type": SubmitTicketPage,
  "/ticket/:id": lazy(async () => import("@/pages/player-ticket")),
  "/accept-invitation": lazy(async () => import("@/pages/AcceptInvitationPage")),
  "/upload-evidence/:token": lazy(async () => import("@/pages/upload-evidence-page")),
  "/verify/:token": lazy(async () => import("@/pages/VerifyPage")),
  "/replay": lazy(async () => import("@/pages/replay-page")),
  "/voice/:token": lazy(async () => import("@/pages/shared-voice-page")),
  "/reset-password": lazy(async () => import("@/pages/ResetPasswordPage")),
};

const PUBLIC_PAGES: Readonly<Record<PagePathOf<"public">, ComponentType>> = {
  "/": lazy(async () => import("@/pages/HomePage")),
  "/knowledgebase": lazy(async () => import("@/pages/KnowledgebasePage")),
  "/article/:articleSlug": lazy(async () => import("@/pages/ArticleDetailPage")),
  "/privacy/moderation": lazy(async () => import("@/pages/moderation-processing-page")),
};

const SHARED_REPLAY_PAGES: Readonly<Record<PagePathOf<"shared-replay">, ComponentType>> = {
  "/replay/:token": lazy(async () => import("@/pages/shared-replay-page")),
};

const SIGNED_OUT_ONLY_PATHS: ReadonlySet<string> = new Set<PagePath>(["/auth", "/panel/auth"]);

function PageSwitch({ pages }: { pages: Readonly<Record<string, ComponentType>> }) {
  return (
    <Switch>
      {Object.entries(pages).map(([path, component]) => (
        SIGNED_OUT_ONLY_PATHS.has(path)
          ? <AuthRoute key={path} path={path} component={component} />
          : <Route key={path} path={path} component={component} />
      ))}
      <Route component={NotFound} />
    </Switch>
  );
}

function SharedReplayRoute() {
  const [location] = useLocation();
  return (
    <ErrorBoundary resetKey={location}>
      <Suspense fallback={<div className="h-dvh bg-black" />}>
        <PageSwitch pages={SHARED_REPLAY_PAGES} />
      </Suspense>
    </ErrorBoundary>
  );
}

function PublicPages({ pages }: { pages: Readonly<Record<string, ComponentType>> }) {
  const [location] = useLocation();
  return (
    <PublicMain>
      <ErrorBoundary resetKey={location}>
        <Suspense fallback={<PageLoader />}>
          <PageSwitch pages={pages} />
        </Suspense>
      </ErrorBoundary>
    </PublicMain>
  );
}

function PanelPages() {
  const [location] = useLocation();
  return (
    <ErrorBoundary resetKey={location}>
      <Suspense fallback={<PageLoader />}>
        <PanelShell />
      </Suspense>
    </ErrorBoundary>
  );
}

function Router() {
  const [location] = useLocation();
  const branch = routeBranch(location, useHomepageEnabled());

  switch (branch.kind) {
    case 'shared-replay':
      return <SharedReplayRoute />;
    case 'redirect':
      return <Redirect to={branch.to} replace />;
    case 'standalone':
      return <PublicPages pages={STANDALONE_PAGES} />;
    case 'public':
      return <PublicPages pages={PUBLIC_PAGES} />;
    case 'panel':
      return <PanelPages />;
  }
}

function Realtime({ identity }: { identity: string }) {
  return (
    <ErrorBoundary resetKey={identity} onFailed={noop}>
      <Suspense fallback={null}>
        <RealtimeProvider />
      </Suspense>
    </ErrorBoundary>
  );
}

function ServerUnreachable({ onRetry }: { onRetry: () => void }) {
  const { t } = useTranslation();
  return (
    <div className="flex flex-col items-center justify-center min-h-screen gap-4 px-4 text-center">
      <h1 className="text-xl font-semibold">{t('pages.unreachable.title')}</h1>
      <p className="text-muted-foreground max-w-md">{t('pages.unreachable.description')}</p>
      <Button type="button" onClick={onRetry}>{t('pages.unreachable.retry')}</Button>
    </div>
  );
}

function AppContent() {
  const { isLoading: isLoadingProfile, user, profileUnavailable, retryProfile } = useAuth();
  const {
    data: publicSettings,
    isLoading: isLoadingSettings,
    isError: isSettingsError,
    refetch: refetchSettings,
  } = usePublicSettings();
  const [location] = useLocation();

  useDocumentTitle();
  const languageReady = useLanguagePreference();

  const profileNeeded = needsSignedInProfile(location);

  if ((profileNeeded && isLoadingProfile) || isLoadingSettings || !languageReady) {
    return (
      <div className="flex items-center justify-center min-h-screen">
        <LoadingSpinner className="h-8 w-8 text-primary" />
      </div>
    );
  }

  const settingsUnavailable = isSettingsError && !publicSettings && !reachableWithoutSettings(location);
  const signedInProfileUnavailable = profileNeeded && profileUnavailable;

  if (settingsUnavailable || signedInProfileUnavailable) {
    return (
      <ServerUnreachable
        onRetry={() => {
          if (settingsUnavailable) void refetchSettings();
          if (signedInProfileUnavailable) retryProfile();
        }}
      />
    );
  }

  const restricted = user !== null && user.secondFactor !== 'satisfied';

  if (restricted && needsSecondFactorGate(location)) {
    return (
      <>
        <Toaster />
        <ErrorBoundary resetKey={location}>
          <Suspense fallback={<PageLoader />}>
            <SecondFactorGate />
          </Suspense>
        </ErrorBoundary>
      </>
    );
  }

  return (
    <>
      {user !== null && <Realtime identity={user.identity} />}
      <Toaster />
      <Router />
    </>
  );
}

function App() {
  return (
    <AuthProvider>
      <TooltipProvider>
        <AppContent />
      </TooltipProvider>
    </AuthProvider>
  );
}

export default App;
