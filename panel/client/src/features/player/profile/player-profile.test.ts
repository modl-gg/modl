import test from 'node:test';
import assert from 'node:assert/strict';
import { create, type MessageInitShape } from '@bufbuild/protobuf';
import { PlayerDetailResponseSchema } from '@proto/modl/v1/player_panel_pb.ts';
import { IPEntrySchema } from '@proto/modl/v1/player_pb.ts';
import { PunishmentResponseSchema } from '@proto/modl/v1/punishment_pb.ts';
import type { PlayerDetail } from '@/features/player/players';
import { mapPunishment } from '@/features/punishment/punishment-mapping.ts';
import type { PlayerTicket } from '@/features/ticket/tickets.ts';
import { buildPlayerProfile, recentHistoryOf, recentTicketsOf, type PlayerRestriction } from './player-profile.ts';

const NOW = Date.UTC(2026, 0, 10, 12);
const HOUR = 3_600_000;
const BAN_ORDINAL = 2;
const MUTE_ORDINAL = 1;
const KICK_ORDINAL = 0;

type PunishmentInit = MessageInitShape<typeof PunishmentResponseSchema>;

function ban(init: PunishmentInit = {}): PunishmentInit {
  return {
    id: 'ban',
    typeOrdinal: BAN_ORDINAL,
    effectiveCategory: 'BAN',
    active: true,
    issued: BigInt(NOW - HOUR),
    started: BigInt(NOW - HOUR),
    ...init,
  };
}

function mute(init: PunishmentInit = {}): PunishmentInit {
  return ban({ id: 'mute', typeOrdinal: MUTE_ORDINAL, effectiveCategory: 'MUTE', ...init });
}

function player(punishments: readonly PunishmentInit[], change: Partial<PlayerDetail> = {}): PlayerDetail {
  return {
    ...create(PlayerDetailResponseSchema, { usernames: [{ username: 'Steve' }] }),
    ipAddresses: [],
    latestIPData: undefined,
    presence: { isOnline: false, firstJoined: null, lastSeen: null },
    punishments: punishments.map((init) => mapPunishment(create(PunishmentResponseSchema, init))),
    ...change,
  };
}

function restriction(punishments: readonly PunishmentInit[]): PlayerRestriction | null {
  return buildPlayerProfile(player(punishments), [], [], NOW).restriction;
}

await test('a ban in force counts before a mute', () => {
  assert.equal(restriction([mute()]), 'muted');
  assert.equal(restriction([mute(), ban()]), 'banned');
  assert.equal(restriction([]), null);
});

await test('a kick restricts nobody', () => {
  assert.equal(restriction([ban({ typeOrdinal: KICK_ORDINAL })]), null);
});

await test('a lifted punishment restricts nobody', () => {
  assert.equal(restriction([ban({ modifications: [{ type: 'MANUAL_PARDON', date: BigInt(NOW - 1) }] })]), null);
  assert.equal(restriction([ban({ modifications: [{ type: 'ROLLBACK', date: BigInt(NOW - 1) }] })]), null);
  assert.equal(restriction([ban({ active: false })]), null);
});

await test('a punishment that ran out since it was loaded restricts nobody', () => {
  assert.equal(restriction([ban({ expires: BigInt(NOW + 1000) })]), 'banned');
  assert.equal(restriction([ban({ expires: BigInt(NOW) })]), null);
  assert.equal(restriction([ban({ expires: BigInt(NOW - 1000) })]), null);
});

await test('the badge of the player follows the state of the history rows', () => {
  const profile = buildPlayerProfile(player([ban({ expires: BigInt(NOW) })]), [], [], NOW);
  assert.deepEqual(profile.history.map((entry) => entry.effectiveState.effectiveActive), [false]);
  assert.equal(profile.restriction, null);
});

await test('the history starts with the newest punishment', () => {
  const profile = buildPlayerProfile(player([
    ban({ id: 'old', issued: BigInt(NOW - 3 * HOUR) }),
    ban({ id: 'new', issued: BigInt(NOW - HOUR) }),
    ban({ id: 'middle', issued: BigInt(NOW - 2 * HOUR) }),
  ]), [], [], NOW);
  assert.deepEqual(profile.history.map((entry) => entry.punishment.id), ['new', 'middle', 'old']);
});

await test('the history names a type as it is called today', () => {
  const profile = buildPlayerProfile(player([
    ban({ id: 'known', typeOrdinal: 8, type: 'Old name', issued: BigInt(NOW) }),
    ban({ id: 'unknown', typeOrdinal: 9, type: 'Deleted type' }),
  ]), [], [{ name: 'New name', ordinal: 8 }], NOW);
  assert.deepEqual(profile.history.map((entry) => entry.typeName), ['New name', 'Deleted type']);
});

await test('last seen is the last logout, else the latest login, else unknown', () => {
  const latestIPData = {
    ...create(IPEntrySchema, { lastLogin: '2026-01-02T00:00:00Z' }),
    loginCount: 3,
    vpnStatus: 'unknown',
  } as const;
  const presence = { isOnline: false, firstJoined: null, lastSeen: '2026-01-05T00:00:00Z' };

  assert.equal(buildPlayerProfile(player([], { presence, latestIPData }), [], [], NOW).lastSeen, '2026-01-05T00:00:00Z');
  assert.equal(buildPlayerProfile(player([], { latestIPData }), [], [], NOW).lastSeen, '2026-01-02T00:00:00Z');
  assert.equal(buildPlayerProfile(player([]), [], [], NOW).lastSeen, null);
});

await test('the recent history holds the last 30 days and everything in force or still to start', () => {
  const issuedDaysAgo = (days: number) => BigInt(NOW - days * 24 * HOUR);
  const { history } = buildPlayerProfile(player([
    ban({ id: 'today', active: false, issued: issuedDaysAgo(0) }),
    ban({ id: 'thirty-days', active: false, issued: issuedDaysAgo(30) }),
    ban({ id: 'older', active: false, issued: issuedDaysAgo(31) }),
    ban({ id: 'old-but-active', issued: issuedDaysAgo(400) }),
    ban({ id: 'old-expired', issued: issuedDaysAgo(400), expires: issuedDaysAgo(390) }),
    ban({ id: 'old-kick', typeOrdinal: KICK_ORDINAL, issued: issuedDaysAgo(400) }),
    ban({ id: 'old-unstarted', active: false, issued: issuedDaysAgo(40), started: undefined }),
    ban({ id: 'old-unstarted-kick', typeOrdinal: KICK_ORDINAL, active: false, issued: issuedDaysAgo(40), started: undefined }),
  ]), [], [], NOW);
  assert.deepEqual(recentHistoryOf(history, NOW).map((entry) => entry.punishment.id), ['today', 'thirty-days', 'old-unstarted', 'old-but-active']);
});

await test('the recent tickets are the last 30 days and everything not closed', () => {
  const ticket = (id: string, status: string, daysAgo: number | null): PlayerTicket => ({
    id,
    status,
    created: daysAgo === null ? null : new Date(NOW - daysAgo * 24 * HOUR).toISOString(),
    subject: undefined,
    type: 'chat',
    creatorName: undefined,
    creatorUuid: undefined,
    reportedPlayer: undefined,
    reportedPlayerUuid: undefined,
    locked: false,
    tags: [],
    assignedTo: [],
  });
  const tickets = [
    ticket('today', 'Closed', 0),
    ticket('thirty-days', 'Closed', 30),
    ticket('older', 'Closed', 31),
    ticket('old-but-open', 'Open', 400),
    ticket('old-unfinished', 'Unfinished', 400),
    ticket('undated', 'Closed', null),
  ];
  assert.deepEqual(recentTicketsOf(tickets, NOW).map(({ id }) => id), ['today', 'thirty-days', 'old-but-open', 'old-unfinished']);
});
