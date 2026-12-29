import type { MessageInitShape } from '@bufbuild/protobuf';
import type {
  DurationDetail,
  DurationDetailSchema,
  OffenseLevelDurations,
  OffenseLevelDurationsSchema,
  PunishmentDurations,
  PunishmentDurationsSchema,
} from '@proto/modl/v1/settings_pb.ts';
import { oneOf } from '@/lib/one-of.ts';
import type { VoiceScopeChoice } from './voice-scope.ts';

export const DURATION_UNITS = ['seconds', 'minutes', 'hours', 'days', 'weeks', 'months'] as const;
export type DurationUnit = (typeof DURATION_UNITS)[number];

export const DURATION_KINDS = ['mute', 'ban', 'permanent mute', 'permanent ban'] as const;
export type DurationKind = (typeof DURATION_KINDS)[number];

export const OFFENSE_LEVELS = ['first', 'medium', 'habitual'] as const;
export type OffenseLevel = (typeof OFFENSE_LEVELS)[number];

export const SEVERITIES = ['low', 'regular', 'severe'] as const;
export type Severity = (typeof SEVERITIES)[number];

export interface DurationSetting {
  value: number;
  unit: DurationUnit;
  type: DurationKind | null;
}

export type OffenseDurations = Record<OffenseLevel, DurationSetting>;
export type SeverityDurations = Record<Severity, OffenseDurations>;

const UNSET_DURATION: DurationSetting = { value: 0, unit: 'hours', type: null };

export const UNSET_OFFENSE_DURATIONS: OffenseDurations = {
  first: UNSET_DURATION,
  medium: UNSET_DURATION,
  habitual: UNSET_DURATION,
};

export const UNSET_SEVERITY_DURATIONS: SeverityDurations = {
  low: UNSET_OFFENSE_DURATIONS,
  regular: UNSET_OFFENSE_DURATIONS,
  severe: UNSET_OFFENSE_DURATIONS,
};

function toDurationSetting(detail: DurationDetail | undefined): DurationSetting {
  if (detail === undefined) return UNSET_DURATION;
  return {
    value: detail.value,
    unit: oneOf(DURATION_UNITS, detail.unit) ?? UNSET_DURATION.unit,
    type: oneOf(DURATION_KINDS, detail.type) ?? null,
  };
}

export function toOffenseDurations(durations: OffenseLevelDurations | undefined): OffenseDurations {
  return {
    first: toDurationSetting(durations?.first),
    medium: toDurationSetting(durations?.medium),
    habitual: toDurationSetting(durations?.habitual),
  };
}

export function toSeverityDurations(durations: PunishmentDurations): SeverityDurations {
  return {
    low: toOffenseDurations(durations.low),
    regular: toOffenseDurations(durations.regular),
    severe: toOffenseDurations(durations.severe),
  };
}

function toDurationDetailInit(setting: DurationSetting): MessageInitShape<typeof DurationDetailSchema> | undefined {
  if (setting.type === null && setting.value === 0) return undefined;
  return { value: setting.value, unit: setting.unit, type: setting.type ?? '' };
}

export function toOffenseDurationsInit(durations: OffenseDurations): MessageInitShape<typeof OffenseLevelDurationsSchema> {
  return {
    first: toDurationDetailInit(durations.first),
    medium: toDurationDetailInit(durations.medium),
    habitual: toDurationDetailInit(durations.habitual),
  };
}

export function toSeverityDurationsInit(durations: SeverityDurations): MessageInitShape<typeof PunishmentDurationsSchema> {
  return {
    low: toOffenseDurationsInit(durations.low),
    regular: toOffenseDurationsInit(durations.regular),
    severe: toOffenseDurationsInit(durations.severe),
  };
}

export interface DurationRules {
  readonly permanentUntilUsernameChange: boolean;
  readonly permanentUntilSkinChange: boolean;
  readonly singleSeverityPunishment: boolean;
  readonly singleSeverityDurations?: OffenseDurations;
  readonly durations?: SeverityDurations;
}

export interface MuteRules extends DurationRules {
  readonly isCustomizable: boolean;
  readonly voiceScope: VoiceScopeChoice | null;
}

export function restrictsIdentity(type: DurationRules): boolean {
  return type.permanentUntilUsernameChange || type.permanentUntilSkinChange;
}

function perSeverity(durations: SeverityDurations): OffenseDurations[] {
  return SEVERITIES.map((severity) => durations[severity]);
}

export function requiredDurations(type: DurationRules): OffenseDurations[] {
  if (restrictsIdentity(type)) return [];
  return type.singleSeverityPunishment
    ? [type.singleSeverityDurations ?? UNSET_OFFENSE_DURATIONS]
    : perSeverity(type.durations ?? UNSET_SEVERITY_DURATIONS);
}

export function durationsInEffect(type: DurationRules): OffenseDurations[] {
  if (restrictsIdentity(type)) return [];
  if (type.singleSeverityPunishment && type.singleSeverityDurations !== undefined) return [type.singleSeverityDurations];
  return type.durations === undefined ? [] : perSeverity(type.durations);
}

export function actionOfKind(kind: DurationKind): 'ban' | 'mute' {
  return kind === 'mute' || kind === 'permanent mute' ? 'mute' : 'ban';
}

function isMute(kind: DurationKind | null): boolean {
  return kind !== null && actionOfKind(kind) === 'mute';
}

export function offersVoiceScope(type: MuteRules): boolean {
  if (!type.isCustomizable) return type.voiceScope !== null;
  return durationsInEffect(type).some((durations) => OFFENSE_LEVELS.some((level) => isMute(durations[level].type)));
}
