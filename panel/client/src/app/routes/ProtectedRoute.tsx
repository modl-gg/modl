import { Redirect, Route, useLocation, useSearch } from "wouter";
import { useAuth } from "@/app/session/use-auth";
import { useHomePath } from "@/app/routes/use-home-path";
import { PageSlide } from "@/app/shell/PageSlide";
import { Loader2 } from "lucide-react";
import { PANEL_HOME_PATH, PANEL_SIGN_IN_PATH, readReturnPath, signInPathReturningTo } from "@/lib/navigation/return-path";

interface ProtectedRouteProps {
  path: string;
  component: React.ComponentType;
}

export function ProtectedRoute({ path, component: Component }: ProtectedRouteProps) {
  const { user, isLoading } = useAuth();
  const [location] = useLocation();
  const search = useSearch();

  return (
    <Route path={path}>
      {(params) => {
        if (isLoading) {
          return (
            <div className="flex items-center justify-center min-h-screen">
              <Loader2 className="h-8 w-8 animate-spin text-primary" />
            </div>
          );
        }

        if (!user) {
          const signInPath = path.startsWith("/panel") ? PANEL_SIGN_IN_PATH : "/auth";
          return <Redirect to={signInPathReturningTo(signInPath, `${location}${search && `?${search}`}${window.location.hash}`)} />;
        }

        return <PageSlide><Component {...params} /></PageSlide>;
      }}
    </Route>
  );
}

interface AuthRouteProps {
  path: string;
  component: React.ComponentType;
}

export function AuthRoute({ path, component: Component }: AuthRouteProps) {
  const { user, isLoading } = useAuth();
  const search = useSearch();
  const homePath = useHomePath();

  return (
    <Route path={path}>
      {(params) => {
        if (isLoading) {
          return (
            <div className="flex items-center justify-center min-h-screen">
              <Loader2 className="h-8 w-8 animate-spin text-primary" />
            </div>
          );
        }

        if (user) {
          return <Redirect to={readReturnPath(search) ?? (path.startsWith(PANEL_SIGN_IN_PATH) ? PANEL_HOME_PATH : homePath)} />;
        }

        return <Component {...params} />;
      }}
    </Route>
  );
}