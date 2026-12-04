import test from 'node:test';
import assert from 'node:assert/strict';
import { isDeepStrictEqual } from 'node:util';

import {
  AUDIT_TARGETS,
  DASHBOARD_TARGETS,
  HOMEPAGE_TARGETS,
  KNOWLEDGEBASE_TARGETS,
  NOTIFICATION_TARGETS,
  isQueryScope,
  playerInvalidationTargets,
  punishmentInvalidationTargets,
  ticketInvalidationTargets,
  type InvalidationTarget,
} from './realtime-invalidation-targets.ts';
import {
  dashboardMetricsQueryKey,
  recentPunishmentsQueryKey,
  recentTicketsQueryKey,
} from '../hooks/data/dashboard-query-keys.ts';
import {
  linkedAccountSearchQueryKey,
  linkedPlayersQueryKey,
  playerQueryKey,
  playerReplaysQueryKey,
  punishmentPreviewQueryKey,
} from '../hooks/data/player-query-keys.ts';
import {
  activePunishmentSearchQueryKey,
  linkedBansQueryKey,
  punishmentLookupQueryKey,
  punishmentQueryKey,
} from '../hooks/data/punishment-query-keys.ts';
import {
  assignedTicketUpdatesQueryKey,
  panelTicketQueryKey,
  playerTicketsQueryKey,
  subscribedTicketUpdatesQueryKey,
  ticketCountsQueryKey,
  ticketListQueryKey,
} from '../hooks/data/ticket-query-keys.ts';

function assertIncludes(targets: readonly InvalidationTarget[], expected: InvalidationTarget): void {
  assert.ok(targets.some((target) => isDeepStrictEqual(target, expected)), JSON.stringify(expected));
}

function isKeyPrefix(target: readonly unknown[], queryKey: readonly unknown[]): boolean {
  return target.length <= queryKey.length
    && target.every((part, index) => isDeepStrictEqual(part, queryKey[index]));
}

function assertCovers(targets: readonly InvalidationTarget[], queryKey: readonly unknown[]): void {
  assert.ok(
    targets.some((target) => !isQueryScope(target) && isKeyPrefix(target, queryKey)),
    JSON.stringify(queryKey),
  );
}

await test('a ticket or appeal change refreshes the ticket lists and the changed ticket', () => {
  const targets = ticketInvalidationTargets('ticket-1');
  assertIncludes(targets, ['/v1/panel/tickets']);
  assertIncludes(targets, ['/v1/panel/tickets/counts']);
  assertIncludes(targets, ['/v1/panel/tickets', 'ticket-1']);
  assertIncludes(targets, ['/v1/panel/dashboard/recent-tickets']);
});

await test('a ticket change covers every ticket query key the data hooks build', () => {
  const targets = ticketInvalidationTargets('ticket-1');
  assertCovers(targets, ticketListQueryKey({ page: 1, search: '' }));
  assertCovers(targets, ticketCountsQueryKey({ search: '' }));
  assertCovers(targets, panelTicketQueryKey('ticket-1'));
  assertCovers(targets, playerTicketsQueryKey('player-1'));
});

await test('a ticket change refreshes the updates on subscribed and assigned tickets', () => {
  for (const targets of [ticketInvalidationTargets(), ticketInvalidationTargets('ticket-1')]) {
    assertCovers(targets, subscribedTicketUpdatesQueryKey(10));
    assertCovers(targets, assignedTicketUpdatesQueryKey(5));
  }
});

await test('a notification change refreshes the updates on subscribed and assigned tickets', () => {
  assertCovers(NOTIFICATION_TARGETS, subscribedTicketUpdatesQueryKey(10));
  assertCovers(NOTIFICATION_TARGETS, assignedTicketUpdatesQueryKey(5));
});

await test('a knowledgebase change refreshes the panel categories, the public knowledgebase, the homepage cards, and the homepage settings', () => {
  assertIncludes(KNOWLEDGEBASE_TARGETS, ['knowledgebaseCategories']);
  assertIncludes(KNOWLEDGEBASE_TARGETS, ['/v1/public/knowledgebase/categories']);
  assertIncludes(KNOWLEDGEBASE_TARGETS, ['/v1/public/knowledgebase/articles']);
  assertIncludes(KNOWLEDGEBASE_TARGETS, ['/v1/public/knowledgebase/search']);
  assertIncludes(KNOWLEDGEBASE_TARGETS, ['/v1/public/homepage-cards']);
  assertIncludes(KNOWLEDGEBASE_TARGETS, ['/v1/panel/settings/homepage']);
});

await test('a homepage change refreshes the public homepage, its cards, and the homepage settings', () => {
  assertIncludes(HOMEPAGE_TARGETS, ['/v1/public/homepage']);
  assertIncludes(HOMEPAGE_TARGETS, ['/v1/public/homepage-cards']);
  assertIncludes(HOMEPAGE_TARGETS, ['/v1/panel/settings/homepage']);
});

await test('a punishment change refreshes the audit views and the punishment dashboard', () => {
  for (const targets of [punishmentInvalidationTargets(), punishmentInvalidationTargets('punishment-1')]) {
    for (const auditTarget of AUDIT_TARGETS) {
      assertIncludes(targets, auditTarget);
    }
    assertIncludes(targets, ['punishments-list']);
    assertIncludes(targets, ['/v1/panel/dashboard/metrics']);
    assertIncludes(targets, ['/v1/panel/dashboard/recent-punishments']);
  }
  assertIncludes(punishmentInvalidationTargets(), ['/v1/panel/players']);
});

await test('a change to one punishment refreshes its detail, linked bans, searches, and lookups', () => {
  const targets = punishmentInvalidationTargets('punishment-1');
  assertCovers(targets, punishmentQueryKey('punishment-1'));
  assertCovers(targets, linkedBansQueryKey('punishment-1'));
  assertCovers(targets, activePunishmentSearchQueryKey('pun'));
  assertCovers(targets, punishmentLookupQueryKey('punishment-1'));
  assertCovers(targets, ['punishments-list', { page: 1 }]);
  assert.ok(!targets.some((target) => !isQueryScope(target) && isKeyPrefix(target, punishmentQueryKey('punishment-2'))));
});

await test('a punishment change without an id refreshes every punishment and player query', () => {
  const targets = punishmentInvalidationTargets();
  assertCovers(targets, punishmentQueryKey('punishment-1'));
  assertCovers(targets, linkedBansQueryKey('punishment-1'));
  assertCovers(targets, activePunishmentSearchQueryKey('pun'));
  assertCovers(targets, punishmentLookupQueryKey('punishment-1'));
  assertCovers(targets, ['/v1/panel/players', 'player-1']);
});

await test('a ticket change refreshes the tickets listed on a player profile', () => {
  assertCovers(ticketInvalidationTargets(), playerTicketsQueryKey('player-1'));
  assertCovers(ticketInvalidationTargets('ticket-1'), playerTicketsQueryKey('player-1'));
});

await test('a player change refreshes that player and the players linked to it', () => {
  const targets = playerInvalidationTargets('player-1');
  assertCovers(targets, ['/v1/panel/players', 'player-1']);
  assertCovers(targets, ['/v1/panel/players', 'player-1', 'replays']);
  assertCovers(targets, ['/v1/panel/players/linked', 'player-1']);
  assert.equal(targets.length, 2);
  assertCovers(playerInvalidationTargets(), ['/v1/panel/players', 'player-2']);
});

await test('a player change covers every player query key the data hooks build for that player', () => {
  const targets = playerInvalidationTargets('player-1');
  assertCovers(targets, playerQueryKey('player-1'));
  assertCovers(targets, playerReplaysQueryKey('player-1'));
  assertCovers(targets, punishmentPreviewQueryKey('player-1', 3, 'first'));
  assertCovers(targets, linkedPlayersQueryKey('player-1'));
  assert.ok(!targets.some((target) => !isQueryScope(target) && isKeyPrefix(target, linkedAccountSearchQueryKey('player-1'))));
  assert.ok(!targets.some((target) => !isQueryScope(target) && isKeyPrefix(target, playerQueryKey('player-2'))));
  assertCovers(playerInvalidationTargets(), playerQueryKey('player-2'));
  assertCovers(punishmentInvalidationTargets(), playerQueryKey('player-2'));
});

await test('dashboard changes cover every dashboard query key the data hooks build', () => {
  assertCovers(DASHBOARD_TARGETS, dashboardMetricsQueryKey('7d'));
  assertCovers(DASHBOARD_TARGETS, recentTicketsQueryKey(5));
  assertCovers(DASHBOARD_TARGETS, recentPunishmentsQueryKey(5));
  assertCovers(ticketInvalidationTargets(), dashboardMetricsQueryKey('7d'));
  assertCovers(ticketInvalidationTargets(), recentTicketsQueryKey(5));
  for (const targets of [punishmentInvalidationTargets(), punishmentInvalidationTargets('punishment-1')]) {
    assertCovers(targets, dashboardMetricsQueryKey('30d'));
    assertCovers(targets, recentPunishmentsQueryKey(5));
  }
});
