import { queryOptions, useQuery, type QueryClient } from '@tanstack/react-query';
import { PanelProfileResponseSchema, type PanelProfileResponse } from '@proto/modl/v1/auth_pb.ts';
import { optionalField } from '@/lib/defined-fields';
import { protoFetch } from '@/api/proto-fetch';
import { ApiHttpError } from '@/api/http-error';
import { GATES_ITS_OBSERVERS, RATE_LIMIT_AWARE_RETRY } from '@/api/query-retry';
import { SIGNED_IN_PROFILE_PATH, SIGNED_IN_PROFILE_QUERY_KEY } from '@/app/session/session-cache';
import { DEFAULT_DATE_FORMAT } from '@/lib/time/date-utils';
import { toSecondFactorState, type SecondFactorStateId } from '@/features/auth/sign-in';

const MINECRAFT_LINK_POLL_INTERVAL_MS = 3_000;
const HTTP_UNAUTHORIZED = 401;
const HTTP_STAFF_NOT_FOUND = 404;

export interface LinkedMinecraftAccount {
  uuid: string;
  username: string;
}

export interface SignedInUser {
  identity: string;
  email: string;
  username: string;
  role: string;
  minecraftAccount: LinkedMinecraftAccount | null;
  language?: string;
  dateFormat: string;
  secondFactor: SecondFactorStateId;
}

function linkedMinecraftAccountOf(profile: PanelProfileResponse): LinkedMinecraftAccount | null {
  return profile.minecraftUuid ? { uuid: profile.minecraftUuid, username: profile.minecraftUsername } : null;
}

function toSignedInUser(profile: PanelProfileResponse): SignedInUser {
  return {
    identity: profile.email.toLowerCase(),
    email: profile.email,
    username: profile.username,
    role: profile.role,
    minecraftAccount: linkedMinecraftAccountOf(profile),
    ...optionalField('language', profile.language || undefined),
    dateFormat: profile.dateFormat || DEFAULT_DATE_FORMAT,
    secondFactor: toSecondFactorState(profile.secondFactorState),
  };
}

const SIGNED_OUT_STATUSES: ReadonlySet<number> = new Set([HTTP_UNAUTHORIZED, HTTP_STAFF_NOT_FOUND]);

function isSignedOutAnswer(error: unknown): boolean {
  return error instanceof ApiHttpError && SIGNED_OUT_STATUSES.has(error.status);
}

async function fetchSignedInUser({ signal }: { signal: AbortSignal }): Promise<SignedInUser | null> {
  try {
    return toSignedInUser(await protoFetch(PanelProfileResponseSchema, SIGNED_IN_PROFILE_PATH, { signal }));
  } catch (error) {
    if (isSignedOutAnswer(error)) return null;
    throw error;
  }
}

const signedInProfileQuery = queryOptions({
  queryKey: SIGNED_IN_PROFILE_QUERY_KEY,
  queryFn: fetchSignedInUser,
  staleTime: Infinity,
  ...RATE_LIMIT_AWARE_RETRY,
  ...GATES_ITS_OBSERVERS,
});

export function useSignedInProfile() {
  return useQuery(signedInProfileQuery);
}

export function useMinecraftLinkPolling(polling: boolean) {
  return useQuery({
    ...signedInProfileQuery,
    refetchInterval: polling ? MINECRAFT_LINK_POLL_INTERVAL_MS : false,
  });
}

export async function refetchSignedInProfile(queryClient: QueryClient): Promise<SignedInUser | null> {
  await queryClient.cancelQueries({ queryKey: SIGNED_IN_PROFILE_QUERY_KEY, exact: true });
  return queryClient.query({ ...signedInProfileQuery, staleTime: 0 });
}

export function isSignedInEmail(queryClient: QueryClient, email: string): boolean {
  const user = queryClient.getQueryData<SignedInUser | null>(SIGNED_IN_PROFILE_QUERY_KEY);
  return user?.email.toLowerCase() === email.toLowerCase();
}

export function forgetMinecraftAccount(queryClient: QueryClient): void {
  queryClient.setQueryData<SignedInUser | null>(SIGNED_IN_PROFILE_QUERY_KEY, (user) => user && { ...user, minecraftAccount: null });
}
