import { Suspense, lazy, type ComponentType } from "react";
import { Switch, Route, Redirect, useLocation } from "wouter";
import { useTranslation } from "react-i18next";
import { noop } from "@tanstack/react-query";
import { Toaster } from "@/components/ui/Toaster";
import { TooltipProvider } from "@/components/ui/Tooltip";
import { AuthProvider, useAuth } from "@/app/session/use-auth";
import { AuthRoute } from "@/app/routes/ProtectedRoute";
import { useDocumentTitle } from "@/app/use-document-title";
import { useHomepageEnabled, usePublicSettings } from "@/app/use-public-settings";
import { useLanguagePreference } from "@/app/use-language-preference";
import { ErrorBoundary } from "@/components/ui/ErrorBoundary";
import { PageLoader } from "@/components/ui/PageLoader";
import { PageSlide } from "@/app/shell/PageSlide";
import { PageTrailProvider } from "@/app/shell/PageTrail";
import { FILLS_ABOVE_LINK_CLASSES, PublicMain } from "@/app/shell/PublicMain";
import { LoadingSpinner } from "@/components/ui/LoadingSpinner";
import { Button } from "@/components/ui/Button";
import {
  needsSecondFactorGate,
  needsSignedInProfile,
  reachableWithoutSettings,
  type PagePath,
  type PagePathOf,
} from "@/app/routes/app-pages";
import { routeBranch } from "@/app/routes/route-branch";

const loadPanelShell = async () => import("@/app/shell/PanelShell");
const PanelShell = lazy(loadPanelShell);
if (window.location.pathname.startsWith("/panel")) void loadPanelShell().catch(noop);

const SecondFactorGate = lazy(async () => ({ default: (await import("@/features/auth/second-factor/SecondFactorGate")).SecondFactorGate }));
const RealtimeProvider = lazy(async () => ({ default: (await import("@/api/realtime/RealtimeProvider")).RealtimeProvider }));
const NotFound = lazy(async () => import("@/app/NotFoundPage"));
const AuthPage = lazy(async () => import("@/features/auth/AuthPage"));

const STANDALONE_PAGES: Readonly<Record<PagePathOf<"standalone">, ComponentType>> = {
  "/auth": AuthPage,
  "/panel/auth": AuthPage,
  "/auth/link": lazy(async () => import("@/features/auth/AuthLinkPage")),
  "/setup/:step?": lazy(async () => import("@/features/setup/SetupPage")),
  "/appeal": lazy(async () => import("@/features/appeal/AppealsPage")),
  "/submit-ticket/:type?": lazy(async () => import("@/features/ticket/public/SubmitTicketPage")),
  "/ticket/:id": lazy(async () => import("@/features/ticket/public/PlayerTicketPage")),
  "/accept-invitation": lazy(async () => import("@/features/auth/invitation/AcceptInvitationPage")),
  "/upload-evidence/:token": lazy(async () => import("@/features/punishment/evidence/UploadEvidencePage")),
  "/verify/:token": lazy(async () => import("@/features/auth/VerifyPage")),
  "/replay": lazy(async () => import("@/features/replay/ReplayPage")),
  "/voice/:token": lazy(async () => import("@/features/voice/SharedVoicePage")),
  "/reset-password": lazy(async () => import("@/features/auth/password/ResetPasswordPage")),
};

const PUBLIC_PAGES: Readonly<Record<PagePathOf<"public">, ComponentType>> = {
  "/": lazy(async () => import("@/features/homepage/HomePage")),
  "/knowledgebase": lazy(async () => import("@/features/knowledgebase/KnowledgebasePage")),
  "/article/:articleSlug": lazy(async () => import("@/features/knowledgebase/ArticleDetailPage")),
  "/privacy/moderation": lazy(async () => import("@/features/privacy/ModerationProcessingPage")),
};

const SHARED_REPLAY_PAGES: Readonly<Record<PagePathOf<"shared-replay">, ComponentType>> = {
  "/replay/:token": lazy(async () => import("@/features/replay/SharedReplayPage")),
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
          <PageSlide className={FILLS_ABOVE_LINK_CLASSES}>
            <PageSwitch pages={pages} />
          </PageSlide>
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
      <PageTrailProvider>
        <Router />
      </PageTrailProvider>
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
