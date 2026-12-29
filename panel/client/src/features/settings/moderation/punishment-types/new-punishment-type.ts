import type { CustomPunishmentCategory, SeverityPoints } from '@/features/settings/moderation/punishment-types/punishment-types';
import type { DurationSetting, OffenseDurations, SeverityDurations } from '@/features/punishment/punishment-durations';

export const DEFAULT_SINGLE_SEVERITY_POINTS = 3;

export const DEFAULT_SINGLE_SEVERITY_DURATIONS: OffenseDurations = {
  first: { value: 24, unit: 'hours', type: 'mute' },
  medium: { value: 3, unit: 'days', type: 'mute' },
  habitual: { value: 7, unit: 'days', type: 'mute' },
};

function daysOfMute(value: number): DurationSetting {
  return { value, unit: 'days', type: 'mute' };
}

function offenseDays(first: number, medium: number, habitual: number): OffenseDurations {
  return { first: daysOfMute(first), medium: daysOfMute(medium), habitual: daysOfMute(habitual) };
}

const DURATIONS: Record<CustomPunishmentCategory, SeverityDurations> = {
  Gameplay: {
    low: offenseDays(1, 3, 7),
    regular: offenseDays(3, 7, 14),
    severe: offenseDays(7, 14, 30),
  },
  Social: {
    low: offenseDays(1, 2, 4),
    regular: offenseDays(2, 4, 7),
    severe: offenseDays(3, 7, 14),
  },
};

const POINTS: Record<CustomPunishmentCategory, SeverityPoints> = {
  Gameplay: { low: 2, regular: 4, severe: 6 },
  Social: { low: 1, regular: 3, severe: 5 },
};

export function newPunishmentDurations(category: CustomPunishmentCategory): SeverityDurations {
  return DURATIONS[category];
}

export function newPunishmentPoints(category: CustomPunishmentCategory): SeverityPoints {
  return POINTS[category];
}
