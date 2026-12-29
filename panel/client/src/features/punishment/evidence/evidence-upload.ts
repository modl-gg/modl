import { skipToken, useMutation, useQuery } from '@tanstack/react-query';
import type { DescMessage, MessageShape } from '@bufbuild/protobuf';
import {
  EvidenceUploadConfirmedSchema,
  EvidenceUploadGrantSchema,
  EvidenceUploadSubmittedSchema,
  EvidenceUploadTokenInfoSchema,
} from '@proto/modl/v1/storage_pb.ts';
import { ApiHttpError } from '@/api/http-error';
import { protoFetch } from '@/api/proto-fetch';
import i18n from '@/lib/i18n';
import { uploadObject, type UploadProgress } from '@/features/media/object-upload';

export interface EvidenceUploadTokenInfo {
  punishmentId: string;
  playerName: string;
  issuerName: string;
  maxUploadBytes: number;
  maxFiles: number;
}

export interface UploadedEvidence {
  url: string;
  key: string;
}

export interface EvidenceSubmission {
  url: string;
  fileName: string;
}

class EvidenceUploadError extends Error {
  constructor(message: string, options?: ErrorOptions) {
    super(message, options);
    this.name = 'EvidenceUploadError';
  }
}

function evidenceUploadPath(token: string, action = ''): string {
  return `/v1/public/evidence-upload/${encodeURIComponent(token)}${action}`;
}

async function requestEvidence<Desc extends DescMessage>(
  path: string,
  schema: Desc,
  failureMessage: string,
  body?: unknown,
): Promise<MessageShape<Desc>> {
  try {
    return await protoFetch(schema, path, body === undefined ? {} : { method: 'POST', body });
  } catch (error) {
    if (error instanceof ApiHttpError) throw error;
    throw new EvidenceUploadError(failureMessage, { cause: error });
  }
}

async function fetchEvidenceUploadToken(token: string): Promise<EvidenceUploadTokenInfo> {
  const info = await requestEvidence(evidenceUploadPath(token), EvidenceUploadTokenInfoSchema, i18n.t('evidence.validateFailed'));
  return {
    punishmentId: info.punishmentId,
    playerName: info.playerName,
    issuerName: info.issuerName,
    maxUploadBytes: Number(info.maxUploadBytes),
    maxFiles: info.maxFiles,
  };
}

export function useEvidenceUploadToken(token: string) {
  return useQuery({
    queryKey: [evidenceUploadPath(token)],
    queryFn: token === '' ? skipToken : async () => fetchEvidenceUploadToken(token),
    retry: false,
    staleTime: Infinity,
    refetchOnWindowFocus: false,
  });
}

async function presignEvidenceUpload(token: string, file: File) {
  const failureMessage = i18n.t('evidence.presignFailed');
  const grant = await requestEvidence(
    evidenceUploadPath(token, '/presign'),
    EvidenceUploadGrantSchema,
    failureMessage,
    { fileName: file.name, contentType: file.type, fileSize: file.size },
  );
  if (grant.presignedUrl === '' || grant.key === '') {
    throw new EvidenceUploadError(failureMessage);
  }
  return grant;
}

async function confirmEvidenceUpload(token: string, key: string): Promise<UploadedEvidence> {
  const failureMessage = i18n.t('evidence.confirmFailed');
  const confirmed = await requestEvidence(
    evidenceUploadPath(token, '/confirm'),
    EvidenceUploadConfirmedSchema,
    failureMessage,
    { key },
  );
  if (confirmed.url === '' || confirmed.key === '') {
    throw new EvidenceUploadError(failureMessage);
  }
  return { url: confirmed.url, key: confirmed.key };
}

export async function uploadEvidenceFile(
  token: string,
  file: File,
  onProgress: (progress: UploadProgress) => void,
): Promise<UploadedEvidence> {
  const presigned = await presignEvidenceUpload(token, file);
  await uploadObject(
    { url: presigned.presignedUrl, method: presigned.method, headers: presigned.requiredHeaders },
    file,
    onProgress,
  );
  return confirmEvidenceUpload(token, presigned.key);
}

async function submitEvidence(token: string, evidence: EvidenceSubmission[]): Promise<void> {
  await requestEvidence(
    evidenceUploadPath(token, '/submit'),
    EvidenceUploadSubmittedSchema,
    i18n.t('evidence.submitFailed'),
    { evidence },
  );
}

export function useSubmitEvidence(token: string) {
  return useMutation({
    mutationFn: async (evidence: EvidenceSubmission[]) => submitEvidence(token, evidence),
  });
}
