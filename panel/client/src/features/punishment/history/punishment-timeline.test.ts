import test from 'node:test';
import assert from 'node:assert/strict';
import { create, type MessageInitShape } from '@bufbuild/protobuf';
import { PunishmentResponseSchema } from '@proto/modl/v1/punishment_pb.ts';
import { mapPunishment } from '../punishment-mapping.ts';
import { getEffectivePunishmentState } from '../punishment-status.ts';
import type { PlayerPunishmentRecord } from '@/features/player/profile/player-profile.ts';
import { punishmentTimeline, type PunishmentTimeline } from './punishment-timeline.ts';

const NOW = Date.UTC(2026, 0, 10, 12);
const HOUR = 3_600_000;

type PunishmentInit = MessageInitShape<typeof PunishmentResponseSchema>;

function timelineOf(init: PunishmentInit, change: Partial<PlayerPunishmentRecord> = {}): PunishmentTimeline | null {
  const punishment = {
    ...mapPunishment(create(PunishmentResponseSchema, { id: 'p1', active: true, started: BigInt(NOW - HOUR), ...init })),
    ...change,
  };
  return punishmentTimeline({
    punishment,
    typeName: 'Cheating',
    punishmentType: undefined,
    effectiveState: getEffectivePunishmentState(punishment, NOW),
  }, NOW);
}

function undated(type: string): Partial<PlayerPunishmentRecord> {
  const { modifications } = mapPunishment(create(PunishmentResponseSchema, { modifications: [{ type }] }));
  return { modifications: modifications.map((modification) => ({ ...modification, date: null })) };
}

await test('a punishment that has not started waits', () => {
  assert.deepEqual(timelineOf({}, { started: null }), { kind: 'waiting' });
});

await test('a running punishment counts down to its end', () => {
  assert.deepEqual(timelineOf({ expires: BigInt(NOW + HOUR) }), { kind: 'expires', at: new Date(NOW + HOUR), remainingMs: HOUR });
});

await test('a punishment has expired from the moment of its end on', () => {
  assert.deepEqual(timelineOf({ expires: BigInt(NOW - HOUR) }), { kind: 'expired', at: new Date(NOW - HOUR), elapsedMs: HOUR });
  assert.deepEqual(timelineOf({ expires: BigInt(NOW) }), { kind: 'expired', at: new Date(NOW), elapsedMs: 0 });
});

await test('an inactive punishment with an end in the future shows no countdown', () => {
  assert.equal(timelineOf({ active: false, expires: BigInt(NOW + HOUR) }), null);
});

await test('a changed duration without an end shows the new duration', () => {
  assert.deepEqual(
    timelineOf({ modifications: [{ type: 'MANUAL_DURATION_CHANGE', effectiveDuration: BigInt(2 * HOUR) }] }),
    { kind: 'duration', durationMs: 2 * HOUR },
  );
  assert.deepEqual(
    timelineOf({ modifications: [{ type: 'APPEAL_DURATION_CHANGE', effectiveDuration: 0n }] }),
    { kind: 'permanent' },
  );
});

await test('a lifted punishment says when it was lifted, whatever its end was', () => {
  const at = new Date(NOW - HOUR);
  assert.deepEqual(
    timelineOf({ expires: BigInt(NOW + HOUR), modifications: [{ type: 'MANUAL_PARDON', date: BigInt(NOW - HOUR) }] }),
    { kind: 'pardoned', at, elapsedMs: HOUR },
  );
  assert.deepEqual(
    timelineOf({ expires: BigInt(NOW + HOUR), modifications: [{ type: 'ROLLBACK', date: BigInt(NOW - HOUR) }] }),
    { kind: 'rolledBack', at, elapsedMs: HOUR },
  );
});

await test('a lift without a date has no elapsed time', () => {
  assert.deepEqual(timelineOf({}, undated('MANUAL_PARDON')), { kind: 'pardoned', at: null, elapsedMs: 0 });
  assert.deepEqual(timelineOf({}, undated('ROLLBACK')), { kind: 'rolledBack', at: null, elapsedMs: 0 });
});

await test('an unreadable end is named as such', () => {
  assert.deepEqual(timelineOf({}, { expires: 'soon' }), { kind: 'invalidExpiry' });
});

await test('a permanent punishment without changes has no timeline', () => {
  assert.equal(timelineOf({}), null);
});
