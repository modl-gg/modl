import { useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  PatchPunishmentDefaultSettingsRequestSchema,
  PunishmentDefaultSettingsEnvelopeSchema,
  type PunishmentDefaultSettings,
} from '@proto/modl/v1/settings_pb.ts';
import { protoSend } from '@/api/proto-fetch';
import type { QueryGate } from '@/api/query-gate';
import { punishmentTypesQuery } from '@/features/punishment/punishments';
import { sectionQuery, toSection } from '@/features/settings/save/settings-section';
import { useVersionedSettingsSave, type SettingsWrite } from '@/features/settings/save/versioned-settings';
import { PUNISHMENT_TYPES_PATH } from '@/features/punishment/punishment-query-keys';

const PUNISHMENT_DEFAULTS_PATH = `${PUNISHMENT_TYPES_PATH}/defaults`;

export interface PunishmentDefaults {
  silent: boolean;
}

export const INITIAL_PUNISHMENT_DEFAULTS: PunishmentDefaults = { silent: false };

function toPunishmentDefaults(settings: PunishmentDefaultSettings | null): PunishmentDefaults {
  return settings === null ? INITIAL_PUNISHMENT_DEFAULTS : { silent: settings.silent };
}

const punishmentDefaultsQuery = sectionQuery(PUNISHMENT_DEFAULTS_PATH, PunishmentDefaultSettingsEnvelopeSchema, toPunishmentDefaults);

export function usePunishmentDefaults({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...punishmentDefaultsQuery, enabled, select: (section) => section?.saved ?? null });
}

export function usePatchPunishmentDefaults() {
  return useVersionedSettingsSave(punishmentDefaultsQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<PunishmentDefaults>) => toSection(await protoSend(
    'PATCH',
    PUNISHMENT_DEFAULTS_PATH,
    PatchPunishmentDefaultSettingsRequestSchema,
    create(PatchPunishmentDefaultSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), settings: value }),
    PunishmentDefaultSettingsEnvelopeSchema,
  ), toPunishmentDefaults), [punishmentTypesQuery().queryKey]);
}
