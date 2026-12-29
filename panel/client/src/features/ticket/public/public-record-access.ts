import { z } from '@/lib/zod';
import { apiFetch, type ApiRequestOptions } from '@/api/api-fetch';
import { apiErrorBodyCode } from '@/api/http-error';

export const RECORD_VERIFICATION_REQUIRED = 'RECORD_VERIFICATION_REQUIRED';

const RECORD_TOKEN_HEADER = 'X-Modl-Record-Token';
const HOUR_MS = 60 * 60 * 1000;

const storedGrantSchema = z.object({
  token: z.string(),
  grant: z.enum(['access-key', 'verification']),
  expiresAt: z.number(),
});

type StoredGrant = z.infer<typeof storedGrantSchema>;
export type PublicRecordGrant = StoredGrant['grant'];

const GRANT_STORAGE: Readonly<Record<PublicRecordGrant, { prefix: string; lifetimeMs: number }>> = {
  'access-key': { prefix: 'modl.recordAccess.', lifetimeMs: 7 * 24 * HOUR_MS },
  verification: { prefix: 'modl.recordVerification.', lifetimeMs: 24 * HOUR_MS },
};

const memoryGrants = new Map<string, StoredGrant>();

function grantStore(): Storage | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

function storageKey(recordId: string, grant: PublicRecordGrant): string {
  return `${GRANT_STORAGE[grant].prefix}${recordId}`;
}

function readStoredGrant(key: string): StoredGrant | null {
  try {
    const parsed: unknown = JSON.parse(grantStore()?.getItem(key) ?? 'null');
    return storedGrantSchema.safeParse(parsed).data ?? null;
  } catch {
    return null;
  }
}

function storeGrant(recordId: string, stored: StoredGrant): void {
  const key = storageKey(recordId, stored.grant);
  memoryGrants.set(key, stored);
  try {
    grantStore()?.setItem(key, JSON.stringify(stored));
  } catch {
    return;
  }
}

function forgetGrant(key: string): void {
  memoryGrants.delete(key);
  try {
    grantStore()?.removeItem(key);
  } catch {
    return;
  }
}

function moveVerificationOutOfAccessKeySlot(recordId: string): void {
  const key = storageKey(recordId, 'access-key');
  const stored = readStoredGrant(key);
  if (stored?.grant !== 'verification') return;
  forgetGrant(key);
  const issuedAt = stored.expiresAt - GRANT_STORAGE['access-key'].lifetimeMs;
  storeGrant(recordId, { ...stored, expiresAt: issuedAt + GRANT_STORAGE.verification.lifetimeMs });
}

function readGrant(recordId: string, grant: PublicRecordGrant): string | null {
  moveVerificationOutOfAccessKeySlot(recordId);
  const key = storageKey(recordId, grant);
  const stored = readStoredGrant(key) ?? memoryGrants.get(key) ?? null;
  if (stored && stored.expiresAt > Date.now()) return stored.token;
  if (stored) forgetGrant(key);
  return null;
}

export function rememberPublicRecordGrant(recordId: string, token: string, grant: PublicRecordGrant): void {
  storeGrant(recordId, { token, grant, expiresAt: Date.now() + GRANT_STORAGE[grant].lifetimeMs });
}

export function readPublicRecordToken(recordId: string): string | null {
  return readGrant(recordId, 'verification') ?? readPublicRecordAccessKey(recordId);
}

export function readPublicRecordAccessKey(recordId: string): string | null {
  return readGrant(recordId, 'access-key');
}

function withRecordToken(headers: HeadersInit | undefined, token: string | null): Headers {
  const merged = new Headers(headers);
  if (token !== null) merged.set(RECORD_TOKEN_HEADER, token);
  return merged;
}

async function asksForVerification(response: Response): Promise<boolean> {
  if (response.status !== 403) return false;
  const bodyText = await response.clone().text().catch(() => '');
  return apiErrorBodyCode(bodyText) === RECORD_VERIFICATION_REQUIRED;
}

export async function publicRecordFetch(recordId: string, subPath = '', options: ApiRequestOptions = {}): Promise<Response> {
  const path = `/v1/public/tickets/${encodeURIComponent(recordId)}${subPath}`;
  const send = async (token: string | null) =>
    apiFetch(path, { ...options, headers: withRecordToken(options.headers, token) });

  const verification = readGrant(recordId, 'verification');
  const accessKey = readPublicRecordAccessKey(recordId);
  const response = await send(verification ?? accessKey);
  if (verification === null || accessKey === null || !await asksForVerification(response)) return response;
  forgetGrant(storageKey(recordId, 'verification'));
  return send(accessKey);
}
