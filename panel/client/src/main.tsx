import { createRoot } from "react-dom/client";
import './lib/i18n';
import App from "@/app/App";
import "./index.css";
import { QueryClientProvider } from "@tanstack/react-query";
import { queryClient } from "@/api/query-client";
import { AppThemeProvider } from "@/app/AppThemeProvider";
import { ErrorBoundary } from "@/components/ui/ErrorBoundary";
import { Router } from "wouter";
import { registerStaleChunkRecovery } from "@/lib/navigation/stale-chunk-recovery";
import { installHistoryGuard, useGuardedBrowserLocation } from "@/lib/navigation/guarded-location";
import { applyInitialColorScheme } from "@/features/public-theme/public-color-scheme";
import { publicPageOf } from "@/app/routes/routes";

registerStaleChunkRecovery();
installHistoryGuard();
applyInitialColorScheme(publicPageOf(window.location.pathname) !== null);

const rootElement = document.getElementById("root");
if (!rootElement) {
  throw new Error("Missing #root element");
}

createRoot(rootElement).render(
  <QueryClientProvider client={queryClient}>
    <Router hook={useGuardedBrowserLocation}>
      <AppThemeProvider>
        <ErrorBoundary resetKey="root">
          <App />
        </ErrorBoundary>
      </AppThemeProvider>
    </Router>
  </QueryClientProvider>
);
