import test from 'node:test';
import assert from 'node:assert/strict';
import { QueryClient, partialMatchKey } from '@tanstack/react-query';

import {
  AUDIT_TARGETS,
  HOMEPAGE_TARGETS,
  KNOWLEDGEBASE_TARGETS,
  NOTIFICATION_TARGETS,
  SETTINGS_TARGETS,
  TICKET_TARGETS,
  invalidateTargets,
  playerInvalidationTargets,
  punishmentInvalidationTargets,
  type InvalidationTarget,
} from './realtime-invalidation-targets.ts';
import {
  AUDIT_CHART_QUERY_ROOTS,
  AUDIT_LOG_QUERY_KEY,
  AUDIT_PUNISHMENT_STAFF_KEY,
  AUDIT_PUNISHMENT_TYPES_KEY,
} from '@/features/audit/audit-query-keys.ts';
import { recentPunishmentsQueryKey, recentTicketsQueryKey } from '@/features/dashboard/dashboard-query-keys.ts';
import {
  linkedAccountSearchQueryKey,
  linkedPlayersQueryKey,
  playerQueryKey,
  playerReplaysQueryKey,
  punishmentPreviewQueryKey,
} from '@/features/player/player-query-keys.ts';
import {
  activePunishmentSearchQueryKey,
  linkedBansQueryKey,
  punishmentLookupQueryKey,
  punishmentQueryKey,
} from '@/features/punishment/punishment-query-keys.ts';
import {
  assignedTicketUpdatesQueryKey,
  automodEpisodesQueryKey,
  isPanelTicketQueryKey,
  panelTicketQueryKey,
  playerTicketsQueryKey,
  ticketListQueryKey,
  ticketsMediaQueryKey,
} from '@/features/ticket/ticket-query-keys.ts';
import { PUBLIC_SETTINGS_PATH } from '../public-queries.ts';

function covers(targets: readonly InvalidationTarget[], queryKey: readonly unknown[]): boolean {
  return targets.some((target) => !('scope' in target) && partialMatchKey(queryKey, target));
}

function assertCovers(targets: readonly InvalidationTarget[], queryKey: readonly unknown[]): void {
  assert.ok(covers(targets, queryKey), JSON.stringify(queryKey));
}

function assertLeaves(targets: readonly InvalidationTarget[], queryKey: readonly unknown[]): void {
  assert.ok(!covers(targets, queryKey), JSON.stringify(queryKey));
}

function assertNoQueryTwice(targets: readonly InvalidationTarget[]): void {
  const keys = targets.flatMap((target) => ('scope' in target ? [] : [target]));
  for (const key of keys) {
    assert.equal(keys.filter((other) => partialMatchKey(key, other)).length, 1, JSON.stringify(key));
  }
}

const ONE_PUNISHMENT = punishmentInvalidationTargets('punishment-1', 'player-1');
const PUNISHMENT_CHANGES = [punishmentInvalidationTargets(), punishmentInvalidationTargets('punishment-1'), ONE_PUNISHMENT];

await test('a ticket change covers every ticket query key the data hooks build', () => {
  assertCovers(TICKET_TARGETS, ticketListQueryKey({ page: 1, search: '' }));
  assertCovers(TICKET_TARGETS, panelTicketQueryKey('ticket-1'));
  assertCovers(TICKET_TARGETS, automodEpisodesQueryKey('ticket-1'));
  assertCovers(TICKET_TARGETS, ticketsMediaQueryKey(['ticket-1', 'ticket-2']));
  assertCovers(TICKET_TARGETS, playerTicketsQueryKey('player-1'));
  assertCovers(TICKET_TARGETS, assignedTicketUpdatesQueryKey(5));
  assertCovers(TICKET_TARGETS, recentTicketsQueryKey(5));
});

await test('the key of a ticket is told apart from the queries below it and from other tickets', () => {
  assert.equal(isPanelTicketQueryKey(panelTicketQueryKey('ticket-1'), 'ticket-1'), true);
  assert.equal(isPanelTicketQueryKey(panelTicketQueryKey('ticket-2'), 'ticket-1'), false);
  assert.equal(isPanelTicketQueryKey(automodEpisodesQueryKey('ticket-1'), 'ticket-1'), false);
  assert.equal(isPanelTicketQueryKey(ticketListQueryKey({ page: 1 }), 'ticket-1'), false);
});

await test('a notification change refreshes the updates on assigned tickets', () => {
  assertCovers(NOTIFICATION_TARGETS, assignedTicketUpdatesQueryKey(5));
  assertLeaves(NOTIFICATION_TARGETS, panelTicketQueryKey('ticket-1'));
});

await test('a knowledgebase change refreshes the panel categories, the public knowledgebase, the homepage cards, and the homepage settings', () => {
  assertCovers(KNOWLEDGEBASE_TARGETS, ['knowledgebaseCategories']);
  assertCovers(KNOWLEDGEBASE_TARGETS, ['/v1/public/knowledgebase/categories']);
  assertCovers(KNOWLEDGEBASE_TARGETS, ['/v1/public/knowledgebase/articles']);
  assertCovers(KNOWLEDGEBASE_TARGETS, ['/v1/public/knowledgebase/search']);
  assertCovers(KNOWLEDGEBASE_TARGETS, ['/v1/public/homepage-cards']);
  assertCovers(KNOWLEDGEBASE_TARGETS, ['/v1/panel/settings/homepage']);
});

await test('a homepage change refreshes the public homepage, its cards, and the homepage settings', () => {
  assertCovers(HOMEPAGE_TARGETS, ['/v1/public/homepage']);
  assertCovers(HOMEPAGE_TARGETS, ['/v1/public/homepage-cards']);
  assertCovers(HOMEPAGE_TARGETS, ['/v1/panel/settings/homepage']);
});

await test('an audit change refreshes the charts, the lists, the staff filter, and the log', () => {
  for (const chart of AUDIT_CHART_QUERY_ROOTS) assertCovers(AUDIT_TARGETS, [...chart, '7d']);
  assertCovers(AUDIT_TARGETS, ['punishments-list', { status: 'all' }]);
  assertCovers(AUDIT_TARGETS, AUDIT_PUNISHMENT_TYPES_KEY);
  assertCovers(AUDIT_TARGETS, AUDIT_PUNISHMENT_STAFF_KEY);
  assertCovers(AUDIT_TARGETS, AUDIT_LOG_QUERY_KEY);
});

await test('a punishment change refreshes the lists that show punishments and none of the charts', () => {
  for (const targets of PUNISHMENT_CHANGES) {
    assertCovers(targets, ['punishments-list', { status: 'all' }]);
    assertCovers(targets, ['staff-details', 'moderator', '7d']);
    assertCovers(targets, AUDIT_PUNISHMENT_TYPES_KEY);
    assertCovers(targets, recentPunishmentsQueryKey(5));
    assertCovers(targets, activePunishmentSearchQueryKey('pun'));
    assertCovers(targets, punishmentLookupQueryKey('punishment-1'));
    assertCovers(targets, punishmentQueryKey('punishment-1'));
    assertCovers(targets, linkedBansQueryKey('punishment-1'));
    assertCovers(targets, playerQueryKey('player-1'));
    for (const chart of AUDIT_CHART_QUERY_ROOTS) assertLeaves(targets, [...chart, '7d']);
  }
});

await test('a change to one punishment of a known player leaves other punishments and players alone', () => {
  assertLeaves(ONE_PUNISHMENT, punishmentQueryKey('punishment-2'));
  assertLeaves(ONE_PUNISHMENT, playerQueryKey('player-2'));
  assertCovers(punishmentInvalidationTargets(), punishmentQueryKey('punishment-2'));
  assertCovers(punishmentInvalidationTargets('punishment-1'), playerQueryKey('player-2'));
});

await test('a player change covers every player query key the data hooks build for that player', () => {
  const targets = playerInvalidationTargets('player-1');
  assertCovers(targets, playerQueryKey('player-1'));
  assertCovers(targets, playerReplaysQueryKey('player-1'));
  assertCovers(targets, punishmentPreviewQueryKey('player-1', 3, 'first'));
  assertCovers(targets, linkedPlayersQueryKey('player-1'));
  assertLeaves(targets, linkedAccountSearchQueryKey('player-1'));
  assertLeaves(targets, playerQueryKey('player-2'));
  assertCovers(playerInvalidationTargets(), playerQueryKey('player-2'));
});

await test('no set names the same query twice', () => {
  for (const targets of [TICKET_TARGETS, AUDIT_TARGETS, KNOWLEDGEBASE_TARGETS, HOMEPAGE_TARGETS, playerInvalidationTargets('player-1'), ...PUNISHMENT_CHANGES]) {
    assertNoQueryTwice(targets);
  }
});

await test('invalidating the settings reaches the panel settings and the public settings, and nothing else', async () => {
  const client = new QueryClient();
  const settingsKeys = [[PUBLIC_SETTINGS_PATH], ['/v1/panel/settings/ai'], ['/v1/panel/settings/live-moderation', 'health']];
  const otherKeys = [panelTicketQueryKey('ticket-1'), playerQueryKey('player-1')];
  for (const key of [...settingsKeys, ...otherKeys]) client.setQueryData(key, 'loaded');

  await invalidateTargets(client, SETTINGS_TARGETS);

  for (const key of settingsKeys) assert.equal(client.getQueryState(key)?.isInvalidated, true, JSON.stringify(key));
  for (const key of otherKeys) assert.equal(client.getQueryState(key)?.isInvalidated, false, JSON.stringify(key));
  client.clear();
});

await test('invalidating a key target reaches the queries below that key', async () => {
  const client = new QueryClient();
  client.setQueryData(automodEpisodesQueryKey('ticket-1'), 'loaded');
  client.setQueryData(playerQueryKey('player-1'), 'loaded');

  await invalidateTargets(client, TICKET_TARGETS);

  assert.equal(client.getQueryState(automodEpisodesQueryKey('ticket-1'))?.isInvalidated, true);
  assert.equal(client.getQueryState(playerQueryKey('player-1'))?.isInvalidated, false);
  client.clear();
});
