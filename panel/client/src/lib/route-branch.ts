import { homepageRedirect } from './home-path.ts';

const STANDALONE_PATHS = ['/auth', '/panel/auth', '/auth/link', '/appeal'];
const STANDALONE_PATH_PREFIXES = ['/ticket/', '/submit-ticket', '/accept-invitation', '/upload-evidence', '/verify/', '/replay', '/voice/', '/setup', '/reset-password'];
const SHARED_REPLAY_PATH_PREFIX = '/replay/';
const PANEL_PATH_PREFIX = '/panel';

export type RouteBranch =
  | { readonly kind: 'shared-replay' }
  | { readonly kind: 'standalone' }
  | { readonly kind: 'redirect'; readonly to: string }
  | { readonly kind: 'public' }
  | { readonly kind: 'panel' };

const isStandalonePage = (location: string) =>
  STANDALONE_PATHS.includes(location) || STANDALONE_PATH_PREFIXES.some((prefix) => location.startsWith(prefix));

export function routeBranch(location: string, homepageEnabled: boolean): RouteBranch {
  if (location.startsWith(SHARED_REPLAY_PATH_PREFIX)) return { kind: 'shared-replay' };
  if (isStandalonePage(location)) return { kind: 'standalone' };
  const redirect = homepageRedirect(location, homepageEnabled);
  if (redirect !== null) return { kind: 'redirect', to: redirect };
  if (!location.startsWith(PANEL_PATH_PREFIX)) return { kind: 'public' };
  return { kind: 'panel' };
}
