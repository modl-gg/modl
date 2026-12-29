import test from 'node:test';
import assert from 'node:assert/strict';

import {
  derivePunishmentStatus,
  endsEnforcement,
  findEnforcementEnd,
  getEffectivePunishmentState,
} from './punishment-status.ts';

const HOUR = 60 * 60 * 1000;
const NOW = Date.parse('2026-06-01T12:00:00Z');
const STARTED = new Date(NOW - 3 * HOUR).toISOString();
const ENDED = new Date(NOW - 2 * HOUR).toISOString();
const CHANGED = new Date(NOW - HOUR).toISOString();

await test('pardons and rollbacks end enforcement and nothing else does', () => {
  for (const type of ['MANUAL_PARDON', 'APPEAL_ACCEPT', 'SYSTEM_PARDON', 'ROLLBACK']) {
    assert.equal(endsEnforcement({ type }), true, type);
  }
  for (const type of ['APPEAL_REJECT', 'MANUAL_DURATION_CHANGE', 'APPEAL_DURATION_CHANGE']) {
    assert.equal(endsEnforcement({ type }), false, type);
  }
});

await test('a rollback ends a running punishment and is shown as a rollback', () => {
  const punishment = { active: true, started: STARTED, modifications: [{ type: 'ROLLBACK', date: ENDED }] };
  assert.equal(getEffectivePunishmentState(punishment, NOW).effectiveActive, false);
  assert.equal(derivePunishmentStatus(punishment, NOW), 'rolledBack');
});

await test('a rollback of a punishment that has not started is shown as a rollback', () => {
  assert.equal(derivePunishmentStatus({ started: null, modifications: [{ type: 'ROLLBACK', date: ENDED }] }, NOW), 'rolledBack');
});

await test('no duration change reactivates a punishment that a pardon or a rollback ended', () => {
  for (const end of ['MANUAL_PARDON', 'ROLLBACK']) {
    for (const effectiveDuration of [0, 24 * HOUR]) {
      for (const date of [STARTED, CHANGED]) {
        const modifications = [{ type: end, date: ENDED }, { type: 'MANUAL_DURATION_CHANGE', date, effectiveDuration }];
        assert.equal(getEffectivePunishmentState({ active: false, modifications }, NOW).effectiveActive, false);
      }
    }
  }
});

await test('a pardon takes precedence over a rollback', () => {
  const modifications = [{ type: 'ROLLBACK', date: ENDED }, { type: 'MANUAL_PARDON', date: CHANGED }];
  assert.equal(findEnforcementEnd(modifications)?.kind, 'pardoned');
  assert.equal(derivePunishmentStatus({ started: STARTED, modifications }, NOW), 'pardoned');
});

await test('a duration change made before the start keeps the server expiry and active flag', () => {
  const expires = new Date(NOW + 22 * HOUR).toISOString();
  const punishment = {
    active: true,
    started: new Date(NOW - 2 * HOUR).toISOString(),
    expires,
    duration: 7 * 24 * HOUR,
    modifications: [{ type: 'MANUAL_DURATION_CHANGE', date: new Date(NOW - 72 * HOUR).toISOString(), effectiveDuration: 24 * HOUR }],
  };
  const state = getEffectivePunishmentState(punishment, NOW);
  assert.equal(state.effectiveActive, true);
  assert.equal(state.effectiveExpiry, expires);
  assert.equal(state.effectiveDuration, 24 * HOUR);
  assert.equal(derivePunishmentStatus(punishment, NOW), 'active');
});

await test('a permanent duration change does not activate a punishment the server reports inactive', () => {
  const punishment = {
    active: false,
    started: STARTED,
    expires: null,
    modifications: [{ type: 'MANUAL_DURATION_CHANGE', date: CHANGED, effectiveDuration: 0 }],
  };
  assert.equal(getEffectivePunishmentState(punishment, NOW).effectiveActive, false);
  assert.equal(derivePunishmentStatus(punishment, NOW), 'inactive');
});

await test('the latest duration change decides the effective duration', () => {
  const modifications = [
    { type: 'MANUAL_DURATION_CHANGE', date: STARTED, effectiveDuration: 48 * HOUR },
    { type: 'APPEAL_DURATION_CHANGE', date: CHANGED, effectiveDuration: 12 * HOUR },
  ];
  assert.equal(getEffectivePunishmentState({ duration: 24 * HOUR, modifications }, NOW).effectiveDuration, 12 * HOUR);
  assert.equal(getEffectivePunishmentState({ duration: 24 * HOUR, modifications: [] }, NOW).effectiveDuration, 24 * HOUR);
});

await test('a modification that ends nothing leaves the status to the active flag', () => {
  for (const type of ['APPEAL_REJECT', 'MANUAL_DURATION_CHANGE']) {
    assert.equal(derivePunishmentStatus({ active: true, started: STARTED, modifications: [{ type }] }, NOW), 'active');
    assert.equal(derivePunishmentStatus({ active: false, started: STARTED, modifications: [{ type }] }, NOW), 'inactive');
  }
});

await test('a punishment stops being active at its expiry, whatever the server said when it was loaded', () => {
  const activeWith = (expires: string | null | undefined) => derivePunishmentStatus({ active: true, started: STARTED, expires }, NOW);
  assert.equal(activeWith(new Date(NOW + 1_000).toISOString()), 'active');
  assert.equal(activeWith(new Date(NOW).toISOString()), 'inactive');
  assert.equal(activeWith(new Date(NOW - 1_000).toISOString()), 'inactive');
  assert.equal(activeWith(null), 'active');
  assert.equal(activeWith(undefined), 'active');
  assert.equal(activeWith('unreadable'), 'active');
});
