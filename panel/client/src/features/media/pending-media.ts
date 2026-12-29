import type { MediaStatusId } from '@/features/media/media-status';

const UPLOAD_WINDOW_MS = 15 * 60_000;

export const PROCESSING_POLL_MS = 5_000;

export interface PendingMedia {
  readonly status: MediaStatusId;
  readonly capturedAt: number | null;
}

export function awaitsUpload(media: PendingMedia, now: number): boolean {
  return media.status === 'pending' && media.capturedAt !== null && now - media.capturedAt < UPLOAD_WINDOW_MS;
}
