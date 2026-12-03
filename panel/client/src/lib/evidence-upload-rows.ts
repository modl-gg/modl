export type EvidenceUploadState =
  | { status: 'pending' }
  | { status: 'uploading'; progress: number }
  | { status: 'uploaded'; url: string; key: string }
  | { status: 'error'; error: string };

export type EvidenceUploadStatus = EvidenceUploadState['status'];

export function hasUploadsInFlight(statuses: readonly EvidenceUploadStatus[]): boolean {
  return statuses.some((status) => status === 'pending' || status === 'uploading');
}
