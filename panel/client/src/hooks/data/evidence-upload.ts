import { skipToken, useMutation, useQuery } from '@tanstack/react-query';
import { fromJsonString, type DescMessage, type MessageShape } from '@bufbuild/protobuf';
import {
  EvidenceUploadConfirmedSchema,
  EvidenceUploadGrantSchema,
  EvidenceUploadSubmittedSchema,
  EvidenceUploadTokenInfoSchema,
} from '@proto/modl/v1/storage_pb.ts';
import { apiFetch, type ApiRequestOptions } from '@/lib/api';
import { apiErrorBodyMessage } from '@/lib/http-error';
import { READ_OPTS } from '@/lib/proto-fetch';
import i18n from '@/lib/i18n';
import { uploadObject, type UploadProgress } from '@/lib/object-upload';

export interface EvidenceUploadTokenInfo {
  punishmentId: string;
  playerName: string;
  issuerName: string;
  maxUploadBytes: number;
}

export interface UploadedEvidence {
  url: string;
  key: string;
}

export interface EvidenceSubmission {
  url: string;
  fileName: string;
  fileType: string;
  fileSize: number;
}

export class EvidenceUploadError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'EvidenceUploadError';
  }
}

function evidenceUploadPath(token: string, action = ''): string {
  return `/v1/public/evidence-upload/${encodeURIComponent(token)}${action}`;
}

function decodeEvidence<Desc extends DescMessage>(schema: Desc, bodyText: string): MessageShape<Desc> | null {
  try {
    return fromJsonString(schema, bodyText, READ_OPTS);
  } catch {
    return null;
  }
}

async function readEvidenceResponse<Desc extends DescMessage>(
  response: Response,
  schema: Desc,
  fallbackMessage: string,
): Promise<MessageShape<Desc>> {
  const bodyText = await response.text().catch(() => '');
  if (!response.ok) {
    throw new EvidenceUploadError(apiErrorBodyMessage(bodyText) ?? fallbackMessage);
  }
  const decoded = decodeEvidence(schema, bodyText);
  if (decoded === null) {
    throw new EvidenceUploadError(fallbackMessage);
  }
  return decoded;
}

interface EvidenceFailureMessages {
  readonly unreachable: string;
  readonly rejected: string;
}

function evidenceFailure(message: string): EvidenceFailureMessages {
  return { unreachable: message, rejected: message };
}

async function requestEvidence<Desc extends DescMessage>(
  path: string,
  options: ApiRequestOptions,
  schema: Desc,
  messages: EvidenceFailureMessages,
): Promise<MessageShape<Desc>> {
  const response = await apiFetch(path, options).catch(() => {
    throw new EvidenceUploadError(messages.unreachable);
  });
  return readEvidenceResponse(response, schema, messages.rejected);
}

async function fetchEvidenceUploadToken(token: string): Promise<EvidenceUploadTokenInfo> {
  const info = await requestEvidence(evidenceUploadPath(token), {}, EvidenceUploadTokenInfoSchema, {
    unreachable: i18n.t('evidence.validateFailed'),
    rejected: i18n.t('evidence.invalidToken'),
  });
  return {
    punishmentId: info.punishmentId,
    playerName: info.playerName,
    issuerName: info.issuerName,
    maxUploadBytes: Number(info.maxUploadBytes),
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
  const failure = evidenceFailure(i18n.t('evidence.presignFailed'));
  const grant = await requestEvidence(
    evidenceUploadPath(token, '/presign'),
    { method: 'POST', body: { fileName: file.name, contentType: file.type, fileSize: file.size } },
    EvidenceUploadGrantSchema,
    failure,
  );
  if (grant.presignedUrl === '' || grant.key === '') {
    throw new EvidenceUploadError(failure.rejected);
  }
  return grant;
}

async function confirmEvidenceUpload(token: string, key: string): Promise<UploadedEvidence> {
  const failure = evidenceFailure(i18n.t('evidence.confirmFailed'));
  const confirmed = await requestEvidence(
    evidenceUploadPath(token, '/confirm'),
    { method: 'POST', body: { key } },
    EvidenceUploadConfirmedSchema,
    failure,
  );
  if (confirmed.url === '' || confirmed.key === '') {
    throw new EvidenceUploadError(failure.rejected);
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
    { method: 'POST', body: { evidence } },
    EvidenceUploadSubmittedSchema,
    evidenceFailure(i18n.t('evidence.submitFailed')),
  );
}

export function useSubmitEvidence(token: string) {
  return useMutation({
    mutationFn: async (evidence: EvidenceSubmission[]) => submitEvidence(token, evidence),
  });
}
