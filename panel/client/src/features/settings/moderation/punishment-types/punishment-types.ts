import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { create, type MessageInitShape } from '@bufbuild/protobuf';
import {
  PunishmentTypeRequestSchema,
  PunishmentTypeSchema,
  type AppealForm,
  type PunishmentPoints,
  type PunishmentType,
} from '@proto/modl/v1/settings_pb.ts';
import { changedFields } from '@/features/settings/save/changed-fields';
import { optionalField } from '@/lib/defined-fields';
import { oneOf } from '@/lib/one-of';
import { protoSend, sendWithoutBody } from '@/api/proto-fetch';
import {
  toOffenseDurations,
  toOffenseDurationsInit,
  toSeverityDurations,
  toSeverityDurationsInit,
  type OffenseDurations,
  type Severity,
  type SeverityDurations,
} from '@/features/punishment/punishment-durations';
import { APPEAL_FORM_FIELD_TYPES, type AppealFormField, type AppealFormSection, type AppealFormSettings } from '@/features/form/forms';
import { voiceScopeChoiceOf, voiceScopeOf, type VoiceScopeChoice } from '@/features/punishment/voice-scope';
import { punishmentTypesQuery } from '@/features/punishment/punishments';
import type { QueryGate } from '@/api/query-gate';
import { PUNISHMENT_TYPES_PATH } from '@/features/punishment/punishment-query-keys';

export const PUNISHMENT_CATEGORIES = ['Gameplay', 'Social', 'Administrative'] as const;
export type PunishmentCategory = (typeof PUNISHMENT_CATEGORIES)[number];
export const CUSTOM_PUNISHMENT_CATEGORIES = ['Gameplay', 'Social'] as const satisfies readonly PunishmentCategory[];
export type CustomPunishmentCategory = (typeof CUSTOM_PUNISHMENT_CATEGORIES)[number];

export function isCustomPunishmentCategory(value: string): value is CustomPunishmentCategory {
  return CUSTOM_PUNISHMENT_CATEGORIES.some((category) => category === value);
}

export type SeverityPoints = Record<Severity, number>;

export interface PunishmentTypeConfig {
  id: number;
  ordinal: number;
  name: string;
  category: PunishmentCategory;
  isCustomizable: boolean;
  durations?: SeverityDurations;
  points?: SeverityPoints;
  customPoints?: number;
  appealForm?: AppealFormSettings;
  staffDescription: string;
  playerDescription: string;
  canBeAltBlocking: boolean;
  canBeStatWiping: boolean;
  isAppealable: boolean;
  singleSeverityPunishment: boolean;
  singleSeverityDurations?: OffenseDurations;
  singleSeverityPoints?: number;
  permanentUntilUsernameChange: boolean;
  permanentUntilSkinChange: boolean;
  voiceScope: VoiceScopeChoice | null;
  silentByDefault: boolean;
}

export interface PunishmentTypeUpdate {
  opened: PunishmentTypeConfig;
  edited: PunishmentTypeConfig;
}

export interface NewPunishmentType {
  name: string;
  category: CustomPunishmentCategory;
  durations: SeverityDurations;
  points: SeverityPoints;
}

function optionalText(value: string): string | undefined {
  return value === '' ? undefined : value;
}

function toSeverityPoints(points: PunishmentPoints): SeverityPoints {
  return { low: points.low, regular: points.regular, severe: points.severe };
}

function toAppealForm(form: AppealForm): AppealFormSettings {
  return {
    fields: form.fields.map((field, index): AppealFormField => ({
      id: field.id,
      type: oneOf(APPEAL_FORM_FIELD_TYPES, field.type) ?? 'text',
      label: field.label,
      ...optionalField('description', optionalText(field.description)),
      required: field.required ?? false,
      order: field.order ?? index,
      options: [...field.options],
      optionSectionMapping: { ...field.optionSectionMapping },
      ...optionalField('sectionId', optionalText(field.sectionId)),
    })),
    sections: form.sections.map((section, index): AppealFormSection => ({
      id: section.id,
      title: section.title,
      ...optionalField('description', optionalText(section.description)),
      order: section.order ?? index,
      hideByDefault: section.hideByDefault,
    })),
  };
}

function toPunishmentCategory(category: string): PunishmentCategory {
  return oneOf(PUNISHMENT_CATEGORIES, category) ?? 'Administrative';
}

export function toPunishmentTypeConfig(type: PunishmentType, ordinal: number): PunishmentTypeConfig {
  return {
    id: type.id ?? ordinal,
    ordinal,
    name: type.name,
    category: toPunishmentCategory(type.category),
    isCustomizable: type.customizable ?? false,
    ...optionalField('durations', type.durations === undefined ? undefined : toSeverityDurations(type.durations)),
    ...optionalField('points', type.points === undefined ? undefined : toSeverityPoints(type.points)),
    ...optionalField('customPoints', type.customPoints),
    ...optionalField('appealForm', type.appealForm === undefined ? undefined : toAppealForm(type.appealForm)),
    staffDescription: type.staffDescription,
    playerDescription: type.playerDescription,
    canBeAltBlocking: type.canBeAltBlocking ?? false,
    canBeStatWiping: type.canBeStatWiping ?? false,
    isAppealable: type.appealable ?? true,
    singleSeverityPunishment: type.singleSeverityPunishment ?? false,
    ...optionalField(
      'singleSeverityDurations',
      type.singleSeverityDurations === undefined ? undefined : toOffenseDurations(type.singleSeverityDurations),
    ),
    ...optionalField('singleSeverityPoints', type.singleSeverityPoints),
    permanentUntilUsernameChange: type.permanentUntilUsernameChange ?? false,
    permanentUntilSkinChange: type.permanentUntilSkinChange ?? false,
    voiceScope: voiceScopeChoiceOf(type.voiceScope),
    silentByDefault: type.silentByDefault ?? false,
  };
}

function toPunishmentTypeConfigs(types: PunishmentType[]): PunishmentTypeConfig[] {
  return types.flatMap((type) => (type.ordinal === undefined ? [] : [toPunishmentTypeConfig(type, type.ordinal)]));
}

type PunishmentTypeRequestInit = MessageInitShape<typeof PunishmentTypeRequestSchema>;

function toAppealFormInit(form: AppealFormSettings): PunishmentTypeRequestInit['appealForm'] {
  return {
    fields: form.fields.map((field) => ({
      id: field.id,
      type: field.type,
      label: field.label,
      ...optionalField('description', field.description),
      required: field.required,
      order: field.order,
      ...optionalField('sectionId', field.sectionId),
      ...optionalField('options', field.options),
      ...optionalField('optionSectionMapping', field.optionSectionMapping),
    })),
    sections: form.sections.map((section) => ({
      id: section.id,
      title: section.title,
      ...optionalField('description', section.description),
      order: section.order,
      ...optionalField('hideByDefault', section.hideByDefault),
    })),
  };
}

function toPunishmentTypeRequest(config: PunishmentTypeConfig) {
  return {
    name: config.name,
    category: config.category,
    durations: config.durations === undefined ? undefined : toSeverityDurationsInit(config.durations),
    singleSeverityDurations: config.singleSeverityDurations === undefined ? undefined : toOffenseDurationsInit(config.singleSeverityDurations),
    singleSeverityPoints: config.singleSeverityPoints,
    points: config.points,
    customPoints: config.customPoints,
    staffDescription: config.staffDescription,
    playerDescription: config.playerDescription,
    singleSeverityPunishment: config.singleSeverityPunishment,
    canBeAltBlocking: config.canBeAltBlocking,
    canBeStatWiping: config.canBeStatWiping,
    appealable: config.isAppealable,
    appealForm: config.appealForm === undefined ? undefined : toAppealFormInit(config.appealForm),
    permanentUntilSkinChange: config.permanentUntilSkinChange,
    permanentUntilUsernameChange: config.permanentUntilUsernameChange,
    voiceScope: config.voiceScope === null ? undefined : voiceScopeOf(config.voiceScope),
    silentByDefault: config.silentByDefault,
  };
}

export function usePunishmentTypeConfigs({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...punishmentTypesQuery(), enabled, refetchOnWindowFocus: false, select: toPunishmentTypeConfigs });
}

function usePunishmentTypesCache() {
  const queryClient = useQueryClient();
  const { queryKey } = punishmentTypesQuery();
  return {
    update: (change: (types: PunishmentType[]) => PunishmentType[]) => {
      queryClient.setQueryData(queryKey, (types) => (types === undefined ? types : change(types)));
    },
  };
}

export function useCreatePunishmentType() {
  const cache = usePunishmentTypesCache();
  return useMutation({
    mutationFn: async (type: NewPunishmentType) => protoSend(
      'POST',
      PUNISHMENT_TYPES_PATH,
      PunishmentTypeRequestSchema,
      create(PunishmentTypeRequestSchema, { ...type, durations: toSeverityDurationsInit(type.durations) }),
      PunishmentTypeSchema,
    ),
    onSuccess: (created) => {
      cache.update((types) => [...types, created]);
    },
  });
}

export function useUpdatePunishmentType() {
  const cache = usePunishmentTypesCache();
  return useMutation({
    mutationFn: async ({ opened, edited }: PunishmentTypeUpdate) => protoSend(
      'PATCH',
      `${PUNISHMENT_TYPES_PATH}/${edited.ordinal}`,
      PunishmentTypeRequestSchema,
      create(PunishmentTypeRequestSchema, changedFields(toPunishmentTypeRequest(opened), toPunishmentTypeRequest(edited))),
      PunishmentTypeSchema,
    ),
    onSuccess: (saved, { edited }) => {
      cache.update((types) => types.map((type) => (type.ordinal === edited.ordinal ? saved : type)));
    },
  });
}

export function useDeletePunishmentType() {
  const cache = usePunishmentTypesCache();
  return useMutation({
    mutationFn: async (ordinal: number): Promise<void> => {
      await sendWithoutBody('DELETE', `${PUNISHMENT_TYPES_PATH}/${ordinal}`);
    },
    onSuccess: (_result, ordinal) => {
      cache.update((types) => types.filter((type) => type.ordinal !== ordinal));
    },
  });
}
