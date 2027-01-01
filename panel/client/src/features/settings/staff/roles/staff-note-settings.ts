import { queryOptions, useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import { PatchStaffNoteSettingsRequestSchema, StaffNoteSettingsEnvelopeSchema, type StaffNoteSettingsEnvelope } from '@proto/modl/v1/settings_pb.ts';
import { inclusiveRangeOf } from '@/api/proto-bounds';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { nullWithoutAccess, requiredSettingsData, toSettingsEnvelope, type SettingsEnvelope } from '../../save/settings-envelope';
import { SETTINGS_STALE_MS, useVersionedSettingsSave } from '../../save/versioned-settings';

const STAFF_NOTE_SETTINGS_PATH = '/v1/panel/settings/staff-notes';

export const STAFF_NOTE_RANGES = {
  notesPerMinute: inclusiveRangeOf(PatchStaffNoteSettingsRequestSchema.field.notesPerMinute),
  warningsOnJoin: inclusiveRangeOf(PatchStaffNoteSettingsRequestSchema.field.warningsOnJoin),
};

export interface StaffNoteSettings {
  notesPerMinute: number;
  warningsOnJoin: number;
}

function toStaffNoteSettings(envelope: StaffNoteSettingsEnvelope): SettingsEnvelope<StaffNoteSettings> {
  const { notesPerMinute, warningsOnJoin } = requiredSettingsData(envelope);
  return { ...toSettingsEnvelope(envelope), data: { notesPerMinute, warningsOnJoin } };
}

const staffNoteSettingsQuery = queryOptions({
  queryKey: [STAFF_NOTE_SETTINGS_PATH],
  queryFn: async () => nullWithoutAccess(async () =>
    toStaffNoteSettings(await protoFetch(StaffNoteSettingsEnvelopeSchema, STAFF_NOTE_SETTINGS_PATH))),
  staleTime: SETTINGS_STALE_MS,
  refetchOnWindowFocus: false,
});

export function useStaffNoteSettings() {
  return useQuery(staffNoteSettingsQuery);
}

export function useUpdateStaffNoteSettings() {
  return useVersionedSettingsSave(staffNoteSettingsQuery.queryKey, async ({ expectedVersion, ...settings }: StaffNoteSettings & { expectedVersion: number }) =>
    toStaffNoteSettings(await protoSend(
      'PATCH',
      STAFF_NOTE_SETTINGS_PATH,
      PatchStaffNoteSettingsRequestSchema,
      create(PatchStaffNoteSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), ...settings }),
      StaffNoteSettingsEnvelopeSchema,
    )));
}
