import {
  UNSET_OFFENSE_DURATIONS,
  UNSET_SEVERITY_DURATIONS,
  actionOfKind,
  offersVoiceScope,
  restrictsIdentity,
  type DurationSetting,
  type DurationUnit,
  type OffenseLevel,
  type Severity,
} from '@/features/punishment/punishment-durations.ts';
import { DEFAULT_VOICE_SCOPE, type VoiceScopeChoice } from '@/features/punishment/voice-scope.ts';
import {
  DEFAULT_SINGLE_SEVERITY_DURATIONS,
  DEFAULT_SINGLE_SEVERITY_POINTS,
  newPunishmentDurations,
  newPunishmentPoints,
} from './new-punishment-type.ts';
import { isPermanentDuration } from './punishment-type-limits.ts';
import { isCustomPunishmentCategory, type PunishmentTypeConfig, type SeverityPoints } from './punishment-types.ts';

export const LENGTH_MODES = ['severity', 'offenses', 'nameChange', 'skinChange'] as const;
export type LengthMode = (typeof LENGTH_MODES)[number];

export type LengthColumn = Severity | 'every';

export type LengthUnit = DurationUnit | 'permanent';

const UNSET_POINTS: SeverityPoints = { low: 0, regular: 0, severe: 0 };

const SEVERITY_COLUMNS: readonly LengthColumn[] = ['low', 'regular', 'severe'];
const EVERY_SEVERITY_COLUMN: readonly LengthColumn[] = ['every'];

export function lengthModeOf(type: PunishmentTypeConfig): LengthMode {
  if (type.permanentUntilUsernameChange) return 'nameChange';
  if (type.permanentUntilSkinChange) return 'skinChange';
  return type.singleSeverityPunishment ? 'offenses' : 'severity';
}

function startingLengths(type: PunishmentTypeConfig, mode: LengthMode): Partial<PunishmentTypeConfig> {
  if (mode === 'offenses' && type.singleSeverityDurations === undefined) {
    return {
      singleSeverityDurations: DEFAULT_SINGLE_SEVERITY_DURATIONS,
      singleSeverityPoints: type.singleSeverityPoints === undefined || type.singleSeverityPoints === 0
        ? DEFAULT_SINGLE_SEVERITY_POINTS
        : type.singleSeverityPoints,
    };
  }
  if (mode === 'severity' && type.durations === undefined && isCustomPunishmentCategory(type.category)) {
    return { durations: newPunishmentDurations(type.category), points: type.points ?? newPunishmentPoints(type.category) };
  }
  return {};
}

export function withStartingLengths(type: PunishmentTypeConfig, saved: PunishmentTypeConfig): PunishmentTypeConfig {
  const mode = lengthModeOf(type);
  return mode === lengthModeOf(saved) ? type : { ...type, ...startingLengths(type, mode) };
}

export function withLengthMode(type: PunishmentTypeConfig, mode: LengthMode): PunishmentTypeConfig {
  return {
    ...type,
    singleSeverityPunishment: mode === 'offenses',
    permanentUntilUsernameChange: mode === 'nameChange',
    permanentUntilSkinChange: mode === 'skinChange',
  };
}

export function lengthColumnsOf(type: PunishmentTypeConfig): readonly LengthColumn[] {
  if (restrictsIdentity(type)) return [];
  return type.singleSeverityPunishment ? EVERY_SEVERITY_COLUMN : SEVERITY_COLUMNS;
}

export function lengthAt(type: PunishmentTypeConfig, column: LengthColumn, level: OffenseLevel): DurationSetting {
  const durations = column === 'every' ? type.singleSeverityDurations : type.durations?.[column];
  return (durations ?? UNSET_OFFENSE_DURATIONS)[level];
}

export function withLengthAt(type: PunishmentTypeConfig, column: LengthColumn, level: OffenseLevel, setting: DurationSetting): PunishmentTypeConfig {
  if (column === 'every') {
    return { ...type, singleSeverityDurations: { ...(type.singleSeverityDurations ?? UNSET_OFFENSE_DURATIONS), [level]: setting } };
  }
  const durations = type.durations ?? UNSET_SEVERITY_DURATIONS;
  return { ...type, durations: { ...durations, [column]: { ...durations[column], [level]: setting } } };
}

export function pointsAt(type: PunishmentTypeConfig, column: LengthColumn): number {
  return (column === 'every' ? type.singleSeverityPoints : type.points?.[column]) ?? 0;
}

export function withPointsAt(type: PunishmentTypeConfig, column: LengthColumn, points: number): PunishmentTypeConfig {
  if (column === 'every') return { ...type, singleSeverityPoints: points };
  return { ...type, points: { ...(type.points ?? UNSET_POINTS), [column]: points } };
}

export function lengthUnitOf(setting: DurationSetting): LengthUnit {
  return isPermanentDuration(setting) ? 'permanent' : setting.unit;
}

export function withLengthUnit(setting: DurationSetting, unit: LengthUnit): DurationSetting {
  const action = setting.type === null ? null : actionOfKind(setting.type);
  if (unit === 'permanent') return { ...setting, type: action === 'mute' ? 'permanent mute' : 'permanent ban' };
  return { value: Math.max(1, setting.value), unit, type: action };
}

export function withLengthAction(setting: DurationSetting, action: 'ban' | 'mute'): DurationSetting {
  if (!isPermanentDuration(setting)) return { ...setting, type: action };
  return { ...setting, type: action === 'mute' ? 'permanent mute' : 'permanent ban' };
}

function voiceScopeInEffect(type: PunishmentTypeConfig): VoiceScopeChoice | null {
  return offersVoiceScope(type) ? type.voiceScope ?? DEFAULT_VOICE_SCOPE : null;
}

export function withRulesInEffect(type: PunishmentTypeConfig): PunishmentTypeConfig {
  const permanent = restrictsIdentity(type);
  return {
    ...type,
    voiceScope: voiceScopeInEffect(type),
    canBeAltBlocking: type.canBeAltBlocking && !permanent,
    canBeStatWiping: type.canBeStatWiping && !permanent,
  };
}
