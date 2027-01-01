import { storedObjectDownloadUrl, storedObjectKey, type MediaTrustPolicy } from '@/features/media/evidence-utils.ts';
import { absoluteWebHref, safeExternalHref } from '@/lib/utils.ts';

export type PreviewKind = 'image' | 'video' | 'audio' | 'pdf' | 'text';

export interface AttachmentFile {
  readonly url: string;
  readonly name: string;
}

export interface PreviewableFile {
  readonly kind: PreviewKind;
  readonly url: string;
  readonly name: string;
  readonly downloadUrl: string;
}

export type AttachmentTarget =
  | { readonly action: 'preview'; readonly file: PreviewableFile }
  | { readonly action: 'download'; readonly name: string; readonly downloadUrl: string }
  | { readonly action: 'leave'; readonly name: string; readonly url: string }
  | { readonly action: 'visit'; readonly name: string; readonly url: string }
  | { readonly action: 'none'; readonly name: string };

const EXTENSIONS: Readonly<Record<PreviewKind, readonly string[]>> = {
  image: ['png', 'apng', 'jpg', 'jpeg', 'jfif', 'gif', 'webp'],
  video: ['mp4', 'webm', 'mov', 'mkv'],
  audio: ['mp3', 'ogg', 'wav', 'm4a'],
  pdf: ['pdf'],
  text: ['txt', 'log', 'md'],
};
const KINDS: readonly PreviewKind[] = ['image', 'video', 'audio', 'pdf', 'text'];

const UNIQUE_PREFIX = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}-(?=.)/i;
const HIDDEN_CHARACTERS = /[\p{Cc}\u200e\u200f\u202a-\u202e\u2066-\u2069]/gu;
const PANEL_PATH = '/panel/';

function extensionOf(name: string): string {
  const start = name.lastIndexOf('.');
  return start < 0 ? '' : name.slice(start + 1).toLowerCase();
}

function decoded(segment: string): string {
  try {
    return decodeURIComponent(segment);
  } catch {
    return segment;
  }
}

function cleanName(name: string): string {
  return name.replace(HIDDEN_CHARACTERS, '').trim();
}

function storedNameOf(key: string): string {
  return cleanName(decoded(key.split('/').at(-1) ?? '')).replace(UNIQUE_PREFIX, '');
}

function shownNameOf(claimedName: string, storedName: string): string {
  const claimed = cleanName(claimedName);
  return claimed !== '' && !claimed.includes('/') && extensionOf(claimed) === extensionOf(storedName) ? claimed : storedName;
}

export function previewKindOf(storedName: string): PreviewKind | null {
  const extension = extensionOf(storedName);
  return KINDS.find((kind) => EXTENSIONS[kind].includes(extension)) ?? null;
}

export function attachmentTarget(file: AttachmentFile, policy: MediaTrustPolicy): AttachmentTarget {
  const key = storedObjectKey(file.url, policy);
  if (key !== null) {
    const storedName = storedNameOf(key);
    const name = shownNameOf(file.name, storedName);
    const kind = previewKindOf(storedName);
    const downloadUrl = storedObjectDownloadUrl(key);
    return kind === null
      ? { action: 'download', name, downloadUrl }
      : { action: 'preview', file: { kind, url: file.url, name, downloadUrl } };
  }
  const href = safeExternalHref(file.url);
  if (href === undefined || absoluteWebHref(new URL(href, policy.origin).href) === undefined) return { action: 'none', name: cleanName(file.name) };
  const { origin, host, pathname } = new URL(href, policy.origin);
  const name = cleanName(file.name) || host;
  return origin === policy.origin && pathname.startsWith(PANEL_PATH)
    ? { action: 'visit', name, url: href }
    : { action: 'leave', name, url: href };
}

export function storedDownloadUrl(target: AttachmentTarget): string | null {
  if (target.action === 'preview') return target.file.downloadUrl;
  return target.action === 'download' ? target.downloadUrl : null;
}

export function targetName(target: AttachmentTarget): string {
  return target.action === 'preview' ? target.file.name : target.name;
}
