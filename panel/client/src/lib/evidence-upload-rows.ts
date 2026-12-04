export type EvidenceUploadState =
  | { status: 'pending' }
  | { status: 'uploading'; progress: number }
  | { status: 'uploaded'; url: string; key: string }
  | { status: 'error'; error: string };

export type EvidenceUploadStatus = EvidenceUploadState['status'];

export function hasUploadsInFlight(statuses: readonly EvidenceUploadStatus[]): boolean {
  return statuses.some((status) => status === 'pending' || status === 'uploading');
}

export interface SizedFile {
  name: string;
  size: number;
}

export interface SizeLimitSplit<T extends SizedFile> {
  fitting: T[];
  oversized: T[];
}

export function splitBySizeLimit<T extends SizedFile>(files: readonly T[], maxUploadBytes: number): SizeLimitSplit<T> {
  return {
    fitting: files.filter((file) => file.size <= maxUploadBytes),
    oversized: files.filter((file) => file.size > maxUploadBytes),
  };
}
