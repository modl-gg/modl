import type { QueryClient, QueryKey } from '@tanstack/react-query';

import { isPublicQueryKey } from '@/api/public-queries.ts';

export const SIGNED_IN_PROFILE_PATH = '/v1/panel/auth/me';
export const SIGNED_IN_PROFILE_QUERY_KEY = [SIGNED_IN_PROFILE_PATH] as const;

function outlivesSignOut(queryKey: QueryKey): boolean {
  return queryKey[0] === SIGNED_IN_PROFILE_PATH || isPublicQueryKey(queryKey);
}

function hasSignedInUser(queryClient: QueryClient): boolean {
  const user = queryClient.getQueryData(SIGNED_IN_PROFILE_QUERY_KEY);
  return user !== undefined && user !== null;
}

export async function invalidateSignedInProfile(queryClient: QueryClient): Promise<void> {
  await queryClient.invalidateQueries({ queryKey: SIGNED_IN_PROFILE_QUERY_KEY, exact: true });
}

export function markSignedOut(queryClient: QueryClient): void {
  void queryClient.cancelQueries({ queryKey: SIGNED_IN_PROFILE_QUERY_KEY, exact: true });
  queryClient.removeQueries({ predicate: (query) => !outlivesSignOut(query.queryKey) });
  queryClient.getMutationCache().clear();
  queryClient.setQueryData(SIGNED_IN_PROFILE_QUERY_KEY, null);
}

export async function replaceSession(queryClient: QueryClient): Promise<void> {
  if (hasSignedInUser(queryClient)) {
    queryClient.getMutationCache().clear();
    void queryClient.resetQueries({ predicate: (query) => !outlivesSignOut(query.queryKey) });
  }
  await invalidateSignedInProfile(queryClient);
}
