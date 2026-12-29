import type { Message } from '@bufbuild/protobuf';
import type { SettingsMeta } from '@proto/modl/v1/settings_pb.ts';
import { isForbiddenError, isUnauthenticatedError } from '@/api/http-error';
import { toNum, tsToIso } from '@/api/proto-ui';

interface SettingsMetaShape {
  version: number;
  updatedAt: string | null;
}

export interface SettingsEnvelope<T> {
  data: T;
  _meta: SettingsMetaShape;
}

export type SettingsEnvelopeMessage = Message & { data?: object | undefined; meta?: SettingsMeta | undefined };

export type DecodedSettingsEnvelope<Envelope extends SettingsEnvelopeMessage> = SettingsEnvelope<NonNullable<Envelope['data']> | null>;

export function toSettingsEnvelope<Envelope extends SettingsEnvelopeMessage>(decoded: Envelope): DecodedSettingsEnvelope<Envelope> {
  return {
    data: decoded.data ?? null,
    _meta: { version: settingsVersion(decoded.meta), updatedAt: tsToIso(decoded.meta?.updatedAt) },
  };
}

export function settingsVersion(meta: SettingsMeta | undefined): number {
  return toNum(meta?.version ?? 0n);
}

export async function nullWithoutAccess<Data>(load: () => Promise<Data>): Promise<Data | null> {
  try {
    return await load();
  } catch (error) {
    if (isUnauthenticatedError(error) || isForbiddenError(error)) return null;
    throw error;
  }
}

export function requiredSettingsData<Data>({ data }: { readonly data?: Data | undefined }): Data {
  if (data === undefined) throw new Error('The settings response carries no data');
  return data;
}
