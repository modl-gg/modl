import type { TFunction } from 'i18next';
import type { PunishmentPreviewResponse_SeverityPreview } from '@proto/modl/v1/punishment_pb.ts';
import { formatCompactDuration } from '@/lib/time/compact-duration.ts';
import {
  isManualPunishment,
  manualPunishmentOf,
  type ManualPunishmentAction,
  type ManualPunishmentDescriptor,
} from '../manual-punishments.ts';
import { DURATION_UNITS, OFFENSE_LEVELS, type DurationUnit, type OffenseLevel } from '../punishment-durations.ts';

export type PunishmentSeverity = 'Lenient' | 'Regular' | 'Aggravated';

interface PunishmentDurationConfig {
  value?: number | undefined;
  unit?: string | undefined;
  type?: string | undefined;
}

interface PunishmentSeverityDurations {
  first?: PunishmentDurationConfig | undefined;
  medium?: PunishmentDurationConfig | undefined;
  habitual?: PunishmentDurationConfig | undefined;
}

export interface PunishmentTypeConfig {
  id?: number | string | undefined;
  name: string;
  category?: string | undefined;
  customizable?: boolean | undefined;
  ordinal?: number | undefined;
  singleSeverityPunishment?: boolean | undefined;
  singleSeverityDurations?: PunishmentSeverityDurations | undefined;
  durations?: {
    low?: PunishmentSeverityDurations | undefined;
    regular?: PunishmentSeverityDurations | undefined;
    severe?: PunishmentSeverityDurations | undefined;
  } | undefined;
  permanentUntilSkinChange?: boolean | undefined;
  permanentUntilUsernameChange?: boolean | undefined;
  canBeAltBlocking?: boolean | undefined;
  canBeStatWiping?: boolean | undefined;
  voiceToggleDefault?: boolean | undefined;
  silentToggleDefault?: boolean | undefined;
}

export interface PunishmentSelection {
  selectedSeverity?: PunishmentSeverity | undefined;
  selectedOffenseLevel?: OffenseLevel | undefined;
  duration?: {
    value: number;
    unit: DurationUnit;
  } | undefined;
  isPermanent?: boolean | undefined;
}

export const SEVERITY_OPTIONS = [
  { value: 'Lenient', labelKey: 'punishment.severityLenient' },
  { value: 'Regular', labelKey: 'punishment.severityRegular' },
  { value: 'Aggravated', labelKey: 'punishment.severityAggravated' },
] as const satisfies readonly { value: PunishmentSeverity; labelKey: string }[];

const OFFENSE_LEVEL_DETAILS = {
  first: { status: 'low', labelKey: 'punishment.offenseLow' },
  medium: { status: 'medium', labelKey: 'punishment.offenseMedium' },
  habitual: { status: 'habitual', labelKey: 'punishment.offenseHabitual' },
} as const satisfies Record<OffenseLevel, { status: string; labelKey: string }>;

export const OFFENSE_LEVEL_OPTIONS = OFFENSE_LEVELS.map((id) => ({ id, ...OFFENSE_LEVEL_DETAILS[id] }));

const SECOND_MILLIS = 1000;
const MINUTE_MILLIS = 60 * SECOND_MILLIS;
const HOUR_MILLIS = 60 * MINUTE_MILLIS;
const DAY_MILLIS = 24 * HOUR_MILLIS;

const DURATION_UNIT_DETAILS = {
  seconds: { millis: SECOND_MILLIS, labelKey: 'punishment.seconds', previewKey: 'punishment.preview.seconds' },
  minutes: { millis: MINUTE_MILLIS, labelKey: 'punishment.minutes', previewKey: 'punishment.preview.minutes' },
  hours: { millis: HOUR_MILLIS, labelKey: 'punishment.hours', previewKey: 'punishment.preview.hours' },
  days: { millis: DAY_MILLIS, labelKey: 'punishment.days', previewKey: 'punishment.preview.days' },
  weeks: { millis: 7 * DAY_MILLIS, labelKey: 'punishment.weeks', previewKey: 'punishment.preview.weeks' },
  months: { millis: 30 * DAY_MILLIS, labelKey: 'punishment.months', previewKey: 'punishment.preview.months' },
} as const satisfies Record<DurationUnit, { millis: number; labelKey: string; previewKey: string }>;

export const DURATION_UNIT_OPTIONS = DURATION_UNITS.map((value) => ({ value, ...DURATION_UNIT_DETAILS[value] }));

export const DURATION_UNIT_MILLIS: ReadonlyMap<string, number> = new Map(DURATION_UNIT_OPTIONS.map((unit) => [unit.value, unit.millis]));

const ACTION_KEYS = {
  kick: { untimed: 'punishment.action.kick', timed: 'punishment.action.kick', permanent: 'punishment.action.kick' },
  mute: { untimed: 'punishment.action.mute', timed: 'punishment.action.muteFor', permanent: 'punishment.action.mutePermanently' },
  ban: { untimed: 'punishment.action.ban', timed: 'punishment.action.banFor', permanent: 'punishment.action.banPermanently' },
  blacklist: { untimed: 'punishment.action.blacklist', timed: 'punishment.action.blacklist', permanent: 'punishment.action.blacklist' },
} as const satisfies Record<ManualPunishmentAction, { untimed: string; timed: string; permanent: string }>;

const UNDECIDED_ACTION_KEY = 'player.tabs.punish';

const PREVIEWED_UNITS = DURATION_UNIT_OPTIONS
  .filter(({ millis }) => millis <= DAY_MILLIS)
  .sort((a, b) => b.millis - a.millis);

type PunishmentAction = keyof typeof ACTION_KEYS;

interface PunishmentOutcome {
  action: string;
  permanent: boolean;
  duration: string | null;
}

export function isPermanentUntilIdentityChange(punishmentType: {
  readonly permanentUntilSkinChange?: boolean | undefined;
  readonly permanentUntilUsernameChange?: boolean | undefined;
}): boolean {
  return punishmentType.permanentUntilSkinChange === true || punishmentType.permanentUntilUsernameChange === true;
}

function identityChangeKey(punishmentType: PunishmentTypeConfig) {
  if (punishmentType.permanentUntilSkinChange !== true) return 'punishment.action.banUntilNameChange';
  return punishmentType.permanentUntilUsernameChange === true
    ? 'punishment.action.banUntilNameOrSkinChange'
    : 'punishment.action.banUntilSkinChange';
}

export function findDurationUnit(value: string) {
  return DURATION_UNIT_OPTIONS.find((unit) => unit.value === value);
}

function isKnownAction(action: string): action is PunishmentAction {
  return Object.hasOwn(ACTION_KEYS, action);
}

function chosenDuration(value: number | undefined, unit: DurationUnit | undefined, t: TFunction): string | null {
  if (value === undefined || !(value > 0) || unit === undefined) return null;
  return t(DURATION_UNIT_DETAILS[unit].previewKey, { count: value });
}

function previewedDuration(durationMs: number, t: TFunction): string | null {
  if (!(durationMs > 0)) return null;
  const unit = PREVIEWED_UNITS.find(({ millis }) => durationMs % millis === 0);
  return unit === undefined ? formatCompactDuration(durationMs, t) : t(unit.previewKey, { count: durationMs / unit.millis });
}

function manualOutcome(manual: ManualPunishmentDescriptor, selection: PunishmentSelection, t: TFunction): PunishmentOutcome {
  const { action } = manual;
  switch (manual.durationMode) {
    case 'none':
      return { action, permanent: false, duration: null };
    case 'permanent':
      return { action, permanent: true, duration: null };
    case 'staffChosen':
      return selection.isPermanent === true
        ? { action, permanent: true, duration: null }
        : { action, permanent: false, duration: chosenDuration(selection.duration?.value, selection.duration?.unit, t) };
  }
}

function previewedOutcome(severityPreview: PunishmentPreviewResponse_SeverityPreview, t: TFunction): PunishmentOutcome {
  return {
    action: severityPreview.punishmentType || 'ban',
    permanent: severityPreview.permanent,
    duration: previewedDuration(Number(severityPreview.durationMs), t),
  };
}

function resolveOutcome(
  punishmentType: PunishmentTypeConfig,
  selection: PunishmentSelection,
  severityPreview: PunishmentPreviewResponse_SeverityPreview | null,
  t: TFunction
): PunishmentOutcome | null {
  const manual = manualPunishmentOf(punishmentType.name);
  if (manual !== undefined) return manualOutcome(manual, selection, t);
  if (severityPreview === null) return null;
  return previewedOutcome(severityPreview, t);
}

export function offenseLevelToApply(
  punishmentType: PunishmentTypeConfig,
  picked: OffenseLevel | undefined,
  offenderStatus: string | undefined
): OffenseLevel | undefined {
  if (punishmentType.singleSeverityPunishment !== true) return undefined;
  if (isManualPunishment(punishmentType.name) || isPermanentUntilIdentityChange(punishmentType)) return undefined;
  return picked ?? OFFENSE_LEVEL_OPTIONS.find((level) => level.status === offenderStatus)?.id;
}

export function describePunishmentAction(
  punishmentType: PunishmentTypeConfig | undefined,
  selection: PunishmentSelection,
  severityPreview: PunishmentPreviewResponse_SeverityPreview | null,
  t: TFunction
): string {
  if (punishmentType === undefined) return t(UNDECIDED_ACTION_KEY);
  if (!isManualPunishment(punishmentType.name) && isPermanentUntilIdentityChange(punishmentType)) {
    return t(identityChangeKey(punishmentType));
  }
  const outcome = resolveOutcome(punishmentType, selection, severityPreview, t);
  if (outcome === null || !isKnownAction(outcome.action)) return t(UNDECIDED_ACTION_KEY);
  const keys = ACTION_KEYS[outcome.action];
  if (outcome.permanent) return t(keys.permanent);
  return outcome.duration === null ? t(keys.untimed) : t(keys.timed, { duration: outcome.duration });
}
