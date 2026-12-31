function isAbsoluteOrRootRelative(url: string): boolean {
  return /^https?:\/\//i.test(url) || url.startsWith('/');
}

const LOCAL_STORAGE_OBJECT_PATH = '/v1/storage/objects/';
const ENCODED_PATH_SEPARATOR = /%(2f|5c|2e)/i;

interface ObjectStoreBase {
  readonly origin: string;
  readonly pathPrefix: string;
}

export interface MediaTrustPolicy {
  readonly origin: string;
  readonly objectStoreBase: ObjectStoreBase | null;
}

function isHttpUrl(url: URL): boolean {
  return url.protocol === 'http:' || url.protocol === 'https:';
}

function objectStoreBaseOf(publicBaseUrl: string | null | undefined): ObjectStoreBase | null {
  const raw = publicBaseUrl?.trim();
  if (!raw) return null;
  try {
    const base = new URL(raw);
    if (!isHttpUrl(base)) return null;
    const pathPrefix = base.pathname.endsWith('/') ? base.pathname : `${base.pathname}/`;
    return { origin: base.origin, pathPrefix };
  } catch {
    return null;
  }
}

export function createMediaTrustPolicy(origin: string, publicBaseUrl: string | null | undefined): MediaTrustPolicy {
  return { origin, objectStoreBase: objectStoreBaseOf(publicBaseUrl) };
}

function resolveMediaUrl(url: string | null | undefined, policy: MediaTrustPolicy): URL | null {
  const candidate = url?.trim();
  if (!candidate || !isAbsoluteOrRootRelative(candidate)) return null;
  try {
    const resolved = new URL(candidate, policy.origin);
    return isHttpUrl(resolved) && !ENCODED_PATH_SEPARATOR.test(resolved.pathname) ? resolved : null;
  } catch {
    return null;
  }
}

function keyBelow(resolved: URL, base: ObjectStoreBase): string | null {
  if (resolved.origin !== base.origin || !resolved.pathname.startsWith(base.pathPrefix)) return null;
  return resolved.pathname.slice(base.pathPrefix.length) || null;
}

export function storedObjectKey(url: string | null | undefined, policy: MediaTrustPolicy): string | null {
  const resolved = resolveMediaUrl(url, policy);
  if (resolved === null) return null;
  const local = keyBelow(resolved, { origin: policy.origin, pathPrefix: LOCAL_STORAGE_OBJECT_PATH });
  return local ?? (policy.objectStoreBase === null ? null : keyBelow(resolved, policy.objectStoreBase));
}

export function storedObjectDownloadUrl(key: string): string {
  return `${LOCAL_STORAGE_OBJECT_PATH}${key}?download=true`;
}

export function isTrustedMediaUrl(url: string | null | undefined, policy: MediaTrustPolicy): boolean {
  return storedObjectKey(url, policy) !== null;
}
