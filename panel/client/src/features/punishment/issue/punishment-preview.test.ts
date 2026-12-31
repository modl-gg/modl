import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';
import { z } from '@/lib/zod.ts';

import type { PunishmentPreviewResponse_SeverityPreview } from '@proto/modl/v1/punishment_pb.ts';
import { describePunishmentAction, offenseLevelToApply, type PunishmentSelection, type PunishmentTypeConfig } from './punishment-preview.ts';

const englishLocale = z.record(z.string(), z.unknown()).parse(
  JSON.parse(readFileSync(new URL('../../../locales/en.json', import.meta.url), 'utf8'))
);

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'en',
  resources: { en: { translation: englishLocale } },
  interpolation: { escapeValue: false },
});
const t = i18n.t.bind(i18n);

const manualMute: PunishmentTypeConfig = { name: 'Manual Mute', ordinal: 1 };
const securityBan: PunishmentTypeConfig = { name: 'Security Ban', ordinal: 3 };
const chatAbuse: PunishmentTypeConfig = {
  name: 'Chat Abuse',
  ordinal: 6,
  durations: {
    regular: { first: { value: 2, unit: 'days', type: 'mute' } },
    severe: { first: { type: 'permanent ban' } },
  },
};
const cheating: PunishmentTypeConfig = {
  name: 'Cheating',
  ordinal: 7,
  singleSeverityPunishment: true,
  singleSeverityDurations: { habitual: { value: 1, unit: 'months', type: 'ban' } },
};

const DAY_MS = 86_400_000;

function previewed(punishmentType: string, durationMs: number, permanent = false): PunishmentPreviewResponse_SeverityPreview {
  return {
    $typeName: 'modl.v1.PunishmentPreviewResponse.SeverityPreview',
    severity: 'regular',
    durationFormatted: 'server text',
    punishmentType,
    permanent,
    newSocialStatus: '',
    newGameplayStatus: '',
    points: 0,
    newSocialPoints: 0,
    newGameplayPoints: 0,
    durationMs: BigInt(durationMs),
  };
}

const describe = (type: PunishmentTypeConfig, selection: PunishmentSelection) =>
  describePunishmentAction(type, selection, null, t);

await test('a manual mute shows the duration the staff member entered', () => {
  assert.equal(describe(manualMute, { duration: { value: 1, unit: 'hours' } }), 'Mute for 1 hour');
  assert.equal(describe(manualMute, { duration: { value: 24, unit: 'hours' } }), 'Mute for 24 hours');
  assert.equal(describe(manualMute, { isPermanent: true }), 'Mute permanently');
});

await test('a security ban never shows a duration left over from another punishment type', () => {
  assert.equal(describe(securityBan, { duration: { value: 3, unit: 'days' } }), 'Ban');
});

await test('a configured punishment shows the outcome the server previews for the selected severity', () => {
  const regular = describePunishmentAction(chatAbuse, { selectedSeverity: 'Regular' }, previewed('mute', 691_200_000), t);
  const aggravated = describePunishmentAction(chatAbuse, { selectedSeverity: 'Aggravated' }, previewed('ban', 0, true), t);
  assert.equal(regular, 'Mute for 8 days');
  assert.equal(aggravated, 'Ban permanently');
});

await test('a previewed kick has no duration', () => {
  assert.equal(
    describePunishmentAction(chatAbuse, { selectedSeverity: 'Lenient' }, previewed('kick', 0), t),
    'Kick',
  );
});

await test('a duration without whole hours is shown in the largest unit that fits exactly', () => {
  const lasting = (durationMs: number) => describePunishmentAction(chatAbuse, { selectedSeverity: 'Regular' }, previewed('ban', durationMs), t);
  assert.equal(lasting(36 * 3_600_000), 'Ban for 36 hours');
  assert.equal(lasting(90 * 60_000), 'Ban for 90 minutes');
});

await test('without a type the button only says that it punishes', () => {
  assert.equal(describePunishmentAction(undefined, {}, null, t), 'Punish');
});

await test('no first-offense duration is promised while the preview of a repeat offender is still loading', () => {
  assert.equal(describe(chatAbuse, { selectedSeverity: 'Regular' }), 'Punish');
  assert.equal(describe(cheating, { selectedOffenseLevel: 'habitual' }), 'Punish');
});

await test('a single-severity punishment shows the duration of the level that will be applied', () => {
  const picked = offenseLevelToApply(cheating, 'medium', 'habitual');
  assert.equal(
    describePunishmentAction(cheating, { selectedOffenseLevel: picked }, previewed('ban', 14 * DAY_MS), t),
    'Ban for 14 days',
  );
});

await test('history preselects the level once the preview arrives', () => {
  assert.equal(offenseLevelToApply(cheating, undefined, undefined), undefined);
  assert.equal(offenseLevelToApply(cheating, undefined, 'low'), 'first');
  assert.equal(offenseLevelToApply(cheating, undefined, 'medium'), 'medium');
  assert.equal(offenseLevelToApply(cheating, undefined, 'habitual'), 'habitual');
});

await test('a manual pick survives a preview that arrives afterwards, in both directions', () => {
  assert.equal(offenseLevelToApply(cheating, 'first', undefined), 'first');
  assert.equal(offenseLevelToApply(cheating, 'first', 'habitual'), 'first');
  assert.equal(offenseLevelToApply(cheating, 'habitual', 'low'), 'habitual');
});

await test('changing to a type without levels applies no level from the previous type', () => {
  const badName: PunishmentTypeConfig = { name: 'Bad Name', singleSeverityPunishment: true, permanentUntilUsernameChange: true };
  assert.equal(offenseLevelToApply(chatAbuse, 'habitual', 'habitual'), undefined);
  assert.equal(offenseLevelToApply(manualMute, 'habitual', 'habitual'), undefined);
  assert.equal(offenseLevelToApply(badName, 'habitual', 'habitual'), undefined);
  assert.equal(describePunishmentAction(badName, {}, previewed('ban', 14 * DAY_MS), t), 'Ban until the username changes');
});

await test('an identity restriction says what lifts it, also before the preview loads', () => {
  const skin: PunishmentTypeConfig = { name: 'Bad Skin', permanentUntilSkinChange: true };
  const both: PunishmentTypeConfig = { name: 'Bad Look', permanentUntilSkinChange: true, permanentUntilUsernameChange: true };
  assert.equal(describePunishmentAction(skin, {}, null, t), 'Ban until the skin changes');
  assert.equal(describePunishmentAction(both, {}, null, t), 'Ban until the username or skin changes');
});

await test('every manual punishment type previews the outcome its descriptor defines', () => {
  const leftover: PunishmentSelection = { duration: { value: 3, unit: 'days' }, isPermanent: true };
  const timed: PunishmentSelection = { duration: { value: 2, unit: 'days' } };
  const expectations: readonly (readonly [PunishmentTypeConfig, PunishmentSelection, string])[] = [
    [{ name: 'Kick', ordinal: 0 }, leftover, 'Kick'],
    [{ name: 'Manual Ban', ordinal: 2 }, timed, 'Ban for 2 days'],
    [{ name: 'Manual Ban', ordinal: 2 }, { isPermanent: true }, 'Ban permanently'],
    [securityBan, leftover, 'Ban'],
    [{ name: 'Linked Ban', ordinal: 4 }, leftover, 'Ban'],
    [{ name: 'Blacklist', ordinal: 5 }, timed, 'Blacklist'],
  ];
  for (const [type, selection, expected] of expectations) {
    assert.equal(describe(type, selection), expected);
  }
});
