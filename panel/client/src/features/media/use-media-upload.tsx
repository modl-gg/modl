import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  ConfirmUploadRequestSchema,
  MediaConfigResponseSchema,
  PresignUploadRequestSchema,
  PresignUploadResponseSchema,
  UploadResponseSchema,
  type MediaConfigResponse,
  type PresignUploadResponse,
  type UploadResponse,
} from '@proto/modl/v1/storage_pb.ts';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';
import { apiErrorCode } from '@/api/http-error';
import { PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries';
import { queryClient } from '@/api/query-client';
import { uploadObject, type UploadProgress } from '@/features/media/object-upload';
import { createMediaTrustPolicy, type MediaTrustPolicy } from '@/features/media/evidence-utils';
import type { UploadEndings } from '@/features/media/upload-endings';
import { isPublicPage } from '@/app/routes/routes';
import { readPublicRecordToken } from '@/features/ticket/public/public-record-access';
import { PANEL_MEDIA_CONFIG_PATH, PUBLIC_MEDIA_CONFIG_PATH } from '@/api/settings-queries';

export interface MediaUploadConfig {
  publicBaseUrl: string;
  supportedEndings: Record<string, UploadEndings>;
  fileSizeLimits: Record<string, number>;
}

export type MediaUploadType = 'evidence' | 'ticket' | 'appeal' | 'article';

const MEDIA_CONFIG_KEYS: Readonly<Record<MediaUploadType, string>> = {
  evidence: 'evidence',
  ticket: 'tickets',
  appeal: 'appeals',
  article: 'articles',
};

export interface MediaUploadRules {
  readonly endings: UploadEndings;
  readonly sizeLimit: number;
}

export function mediaUploadRules(config: MediaUploadConfig, uploadType: MediaUploadType): MediaUploadRules | undefined {
  const configKey = MEDIA_CONFIG_KEYS[uploadType];
  const endings = config.supportedEndings[configKey];
  const sizeLimit = config.fileSizeLimits[configKey];
  if (endings === undefined || Object.keys(endings).length === 0 || sizeLimit === undefined || sizeLimit <= 0) {
    return undefined;
  }
  return { endings, sizeLimit };
}

type UploadMetadata = Readonly<Record<string, unknown>>;

const ENTITY_ID_KEYS = ['entityId', 'ticketId', 'appealId'] as const;
const ACCESS_TOKEN_KEYS = ['accessToken', 'ticketToken'] as const;

function toMediaUploadConfig(response: MediaConfigResponse): MediaUploadConfig {
  return {
    publicBaseUrl: response.publicBaseUrl,
    supportedEndings: Object.fromEntries(
      Object.entries(response.supportedTypes).map(([category, supported]) => [category, supported.endings]),
    ),
    fileSizeLimits: Object.fromEntries(
      Object.entries(response.fileSizeLimits).map(([category, limit]) => [category, toNum(limit)]),
    ),
  };
}

export function useMediaUploadConfig(forVisitors = isPublicPage()) {
  const path = forVisitors ? PUBLIC_MEDIA_CONFIG_PATH : PANEL_MEDIA_CONFIG_PATH;
  return useQuery<MediaUploadConfig>({
    queryKey: [path],
    queryFn: async () => toMediaUploadConfig(await protoFetch(MediaConfigResponseSchema, path)),
    staleTime: 5 * 60 * 1000,
    refetchOnWindowFocus: false,
  });
}

export function useMediaTrustPolicy(): MediaTrustPolicy {
  const { data } = useMediaUploadConfig();
  const publicBaseUrl = data?.publicBaseUrl;
  return useMemo(() => createMediaTrustPolicy(window.location.origin, publicBaseUrl), [publicBaseUrl]);
}

function getEndpointPrefix(): string {
  return isPublicPage() ? '/v1/public/media' : '/v1/panel/media';
}

function firstText(metadata: UploadMetadata, keys: readonly string[]): string | undefined {
  for (const key of keys) {
    const value = metadata[key];
    if (typeof value === 'string' && value.length > 0) return value;
  }
  return undefined;
}

function resolveUploadContext(metadata: UploadMetadata): { entityId: string | undefined; accessToken: string | undefined } {
  const entityId = firstText(metadata, ENTITY_ID_KEYS)?.trim() || undefined;

  let accessToken = firstText(metadata, ACCESS_TOKEN_KEYS);
  if (!accessToken && entityId) {
    const normalized = entityId.toLowerCase();
    if (normalized !== 'new' && normalized !== 'unknown') {
      accessToken = readPublicRecordToken(entityId) ?? undefined;
    }
  }

  return { entityId, accessToken };
}

async function getPresignedUrl(file: File, uploadType: MediaUploadType, metadata: UploadMetadata): Promise<PresignUploadResponse> {
  const context = resolveUploadContext(metadata);
  const request = create(PresignUploadRequestSchema, {
    uploadType,
    fileName: file.name,
    fileSize: BigInt(file.size),
    contentType: file.type,
    entityId: context.entityId,
    accessToken: context.accessToken,
  });
  return protoSend('POST', `${getEndpointPrefix()}/presign`, PresignUploadRequestSchema, request, PresignUploadResponseSchema);
}

async function confirmUpload(key: string, metadata: UploadMetadata): Promise<UploadResponse> {
  const { accessToken } = resolveUploadContext(metadata);
  const request = create(ConfirmUploadRequestSchema, { key, accessToken });
  return protoSend('POST', `${getEndpointPrefix()}/confirm`, ConfirmUploadRequestSchema, request, UploadResponseSchema);
}

const VISITOR_SPACE_REFUSALS: ReadonlySet<string | null> = new Set(['UPLOAD_VISITOR_STORAGE_FULL', 'UPLOAD_TEMPORARY_LIMIT']);

function refreshVisitorSpace(error: unknown): void {
  if (VISITOR_SPACE_REFUSALS.has(apiErrorCode(error))) {
    void queryClient.invalidateQueries({ queryKey: PUBLIC_SETTINGS_QUERY_KEY });
  }
}

export async function uploadMedia(
  file: File,
  uploadType: MediaUploadType,
  metadata: UploadMetadata = {},
  onProgress?: (progress: UploadProgress) => void,
): Promise<{ url: string; key: string }> {
  const presign = await getPresignedUrl(file, uploadType, metadata).catch((error: unknown) => {
    refreshVisitorSpace(error);
    throw error;
  });

  await uploadObject(
    { url: presign.presignedUrl, method: presign.method, headers: presign.requiredHeaders },
    file,
    onProgress,
  );

  const confirmed = await confirmUpload(presign.key, metadata);

  return { url: confirmed.url, key: confirmed.key };
}
