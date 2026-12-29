import assert from 'node:assert/strict';
import test from 'node:test';
import { OFFENSE_LEVELS, SEVERITIES } from '@/features/punishment/punishment-durations';
import { newPunishmentDurations, newPunishmentPoints } from './new-punishment-type.ts';

const CATEGORIES = ['Gameplay', 'Social'] as const;

const EXPECTED_DAYS = {
  Gameplay: { low: [1, 3, 7], regular: [3, 7, 14], severe: [7, 14, 30] },
  Social: { low: [1, 2, 4], regular: [2, 4, 7], severe: [3, 7, 14] },
} as const;

const EXPECTED_POINTS = {
  Gameplay: { low: 2, regular: 4, severe: 6 },
  Social: { low: 1, regular: 3, severe: 5 },
} as const;

for (const category of CATEGORIES) {
  await test(`a new ${category} type mutes for whole days`, () => {
    const durations = newPunishmentDurations(category);
    for (const severity of SEVERITIES) {
      assert.deepEqual(
        OFFENSE_LEVELS.map((level) => durations[severity][level]),
        EXPECTED_DAYS[category][severity].map((value) => ({ value, unit: 'days', type: 'mute' })),
      );
    }
  });

  await test(`the lengths of a new ${category} type never shrink with the offense level or the severity`, () => {
    const durations = newPunishmentDurations(category);
    const lengths = SEVERITIES.map((severity) => OFFENSE_LEVELS.map((level) => durations[severity][level].value));
    for (const row of lengths) {
      assert.deepEqual(row, row.toSorted((left, right) => left - right));
    }
    for (const index of OFFENSE_LEVELS.keys()) {
      const column = lengths.map((row) => row[index] ?? 0);
      assert.deepEqual(column, column.toSorted((left, right) => left - right));
    }
  });

  await test(`a new ${category} type starts with the points of its category`, () => {
    assert.deepEqual(newPunishmentPoints(category), EXPECTED_POINTS[category]);
  });
}
