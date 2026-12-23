import { MediaStatus } from '@proto/modl/v1/media_pb.ts';

export type MediaStatusId = 'pending' | 'complete' | 'failed';

const STATUSES: Readonly<Record<MediaStatus, MediaStatusId>> = {
  [MediaStatus.UNSPECIFIED]: 'failed',
  [MediaStatus.PENDING]: 'pending',
  [MediaStatus.COMPLETE]: 'complete',
  [MediaStatus.FAILED]: 'failed',
};

export function mediaStatusOf(status: MediaStatus): MediaStatusId {
  return STATUSES[status];
}
