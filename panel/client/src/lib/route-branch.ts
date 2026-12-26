import { branchOf } from './app-pages.ts';
import { homepageRedirect } from './home-path.ts';

export type RouteBranch =
  | { readonly kind: 'shared-replay' }
  | { readonly kind: 'standalone' }
  | { readonly kind: 'redirect'; readonly to: string }
  | { readonly kind: 'public' }
  | { readonly kind: 'panel' };

export function routeBranch(location: string, homepageEnabled: boolean): RouteBranch {
  const kind = branchOf(location);
  if (kind !== 'public') return { kind };
  const redirect = homepageRedirect(location, homepageEnabled);
  return redirect === null ? { kind } : { kind: 'redirect', to: redirect };
}
