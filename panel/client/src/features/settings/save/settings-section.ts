import { queryOptions } from '@tanstack/react-query';
import type { GenMessage } from '@bufbuild/protobuf/codegenv2';
import { protoFetch } from '@/api/proto-fetch';
import { nullWithoutAccess, toSettingsEnvelope, type SettingsEnvelopeMessage } from './settings-envelope';
import { SETTINGS_STALE_MS } from './versioned-settings';

export function toSection<Envelope extends SettingsEnvelopeMessage, Value>(
  decoded: Envelope,
  toValue: (data: NonNullable<Envelope['data']> | null) => Value,
) {
  const envelope = toSettingsEnvelope(decoded);
  return { ...envelope, saved: { value: toValue(envelope.data), version: envelope._meta.version } };
}

export function sectionQuery<Envelope extends SettingsEnvelopeMessage, Value>(
  path: string,
  schema: GenMessage<Envelope>,
  toValue: (data: NonNullable<Envelope['data']> | null) => Value,
) {
  const load = async () => nullWithoutAccess(async () => {
    const decoded: Envelope = await protoFetch(schema, path);
    return toSection(decoded, toValue);
  });
  return queryOptions({
    queryKey: [path],
    queryFn: load,
    staleTime: SETTINGS_STALE_MS,
    refetchOnWindowFocus: false,
  });
}
