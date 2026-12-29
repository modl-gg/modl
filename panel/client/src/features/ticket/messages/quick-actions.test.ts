import test from 'node:test';
import assert from 'node:assert/strict';

import type { QuickResponseAction, QuickResponseSettings } from '@proto/modl/v1/settings_pb.ts';
import {
  choiceOfValue,
  choiceValue,
  closesTicket,
  draftWithChoice,
  isReduceAction,
  offersPunishment,
  quickActionsFor,
  replyActionLabel,
  resolveChoice,
  type ReplyChoice,
} from './quick-actions.ts';

function action(name: string, closeTicket: boolean, appealAction = ''): QuickResponseAction {
  return { $typeName: 'modl.v1.QuickResponseAction', id: name, name, message: name, closeTicket, appealAction };
}

const SETTINGS: QuickResponseSettings = {
  $typeName: 'modl.v1.QuickResponseSettings',
  categories: [
    {
      $typeName: 'modl.v1.QuickResponseCategory',
      id: 'appeals',
      name: 'Appeals',
      ticketTypes: ['appeal'],
      actions: [
        action('Pardon', true, 'pardon'),
        action('Reject', true, 'reject'),
        action('Resolved', true),
        action('Need more info', false),
      ],
    },
  ],
};

function namesFor(mayClose: boolean): string[] {
  return quickActionsFor(SETTINGS, 'appeal', () => true, mayClose).map((entry) => entry.action.name);
}

await test('closing actions without an appeal decision need the close permission', () => {
  assert.deepEqual(namesFor(false), ['Pardon', 'Reject', 'Need more info']);
});

await test('staff who may close tickets see every action', () => {
  assert.deepEqual(namesFor(true), ['Pardon', 'Reject', 'Resolved', 'Need more info']);
});

await test('appeal decisions still follow the decision permission', () => {
  const names = quickActionsFor(SETTINGS, 'appeal', (decision) => decision !== 'pardon', true)
    .map((entry) => entry.action.name);

  assert.deepEqual(names, ['Reject', 'Resolved', 'Need more info']);
});

await test('only an action with the reduce decision asks for a reduced duration', () => {
  assert.equal(isReduceAction(action('Reduce', true, 'reduce')), true);
  assert.equal(isReduceAction(action('Reduce the ban', true)), false);
  assert.equal(isReduceAction(undefined), false);
});

await test('a quick response category stored with an alias of the ticket category still applies', () => {
  const settings: QuickResponseSettings = {
    $typeName: 'modl.v1.QuickResponseSettings',
    categories: [
      { $typeName: 'modl.v1.QuickResponseCategory', id: 'reports', name: 'Reports', ticketTypes: ['player_report'], actions: [action('Accept', false)] },
      { $typeName: 'modl.v1.QuickResponseCategory', id: 'chat', name: 'Chat', ticketTypes: ['chat'], actions: [action('Warn', false)] },
    ],
  };

  assert.deepEqual(quickActionsFor(settings, 'player', () => true, true).map((entry) => entry.action.name), ['Accept']);
  assert.deepEqual(quickActionsFor(settings, 'chat', () => true, true).map((entry) => entry.action.name), ['Warn']);
  assert.deepEqual(quickActionsFor(settings, 'support', () => true, true), []);
});

function settingsOf(categories: Readonly<Record<string, QuickResponseAction[]>>): QuickResponseSettings {
  return {
    $typeName: 'modl.v1.QuickResponseSettings',
    categories: Object.entries(categories).map(([id, actions]) => ({
      $typeName: 'modl.v1.QuickResponseCategory',
      id,
      name: id,
      ticketTypes: ['player'],
      actions,
    })),
  };
}

function entriesOf(categories: Readonly<Record<string, QuickResponseAction[]>>) {
  return quickActionsFor(settingsOf(categories), 'player', () => true, true);
}

function pick(entries: ReturnType<typeof entriesOf>, index: number) {
  return resolveChoice(choiceOfValue(choiceValue({ kind: 'quick', key: entries[index]?.key ?? '' })), entries);
}

await test('actions with the same name and id in two categories stay separate choices', () => {
  const entries = entriesOf({
    first: [{ ...action('Accept', false), message: 'first' }],
    second: [{ ...action('Accept', true), message: 'second' }],
  });

  assert.equal(new Set(entries.map(({ key }) => key)).size, 2);
  assert.deepEqual(pick(entries, 0), { kind: 'quick', action: entries[0]?.action });
  assert.deepEqual(pick(entries, 1), { kind: 'quick', action: entries[1]?.action });
  assert.equal(closesTicket(pick(entries, 0)), false);
  assert.equal(closesTicket(pick(entries, 1)), true);
});

await test('actions without an id stay separate choices', () => {
  const entries = entriesOf({ reports: [{ ...action('Warn', false), id: '' }, { ...action('Kick', false), id: '' }] });

  assert.equal(replyActionLabel(pick(entries, 0)), 'Warn');
  assert.equal(replyActionLabel(pick(entries, 1)), 'Kick');
});

await test('an action named like a built-in choice keeps its own behavior', () => {
  const entries = entriesOf({ reports: [action('Comment', true), action('Close', false)] });

  assert.equal(closesTicket(pick(entries, 0)), true);
  assert.equal(closesTicket(pick(entries, 1)), false);
  assert.deepEqual(resolveChoice(choiceOfValue('comment'), entries), { kind: 'comment' });
  assert.deepEqual(resolveChoice(choiceOfValue('close'), entries), { kind: 'close' });
  assert.equal(replyActionLabel({ kind: 'comment' }), 'Comment');
  assert.equal(replyActionLabel({ kind: 'close' }), 'Close');
});

await test('a choice whose action is gone becomes a comment', () => {
  assert.deepEqual(resolveChoice({ kind: 'quick', key: 'gone' }, entriesOf({ reports: [action('Warn', false)] })), { kind: 'comment' });
});

await test('losing the close permission does not shift the keys of the other actions', () => {
  const settings = settingsOf({ reports: [{ ...action('Close it', true), id: 'same' }, { ...action('Ask', false), id: 'same' }] });
  const [, asked] = quickActionsFor(settings, 'player', () => true, true);
  const [onlyAsked] = quickActionsFor(settings, 'player', () => true, false);

  assert.equal(asked?.action.name, 'Ask');
  assert.deepEqual(onlyAsked, asked);
});

await test('only report categories offer the punishment of an action', () => {
  const entries = quickActionsFor(
    settingsOf({ reports: [{ ...action('Punish', true), showPunishment: true }] }),
    'player',
    () => true,
    true,
  );

  assert.equal(offersPunishment(entries, 'player'), true);
  assert.equal(offersPunishment(entries, 'support'), false);
  assert.equal(offersPunishment(entriesOf({ reports: [action('Warn', false)] }), 'player'), false);
});

const CLOSE: ReplyChoice = { kind: 'close' };

await test('a choice fills in its template while nothing was typed', () => {
  const blank = { text: ' ', template: '', choice: { kind: 'comment' } } as const;
  assert.deepEqual(draftWithChoice(blank, CLOSE, 'Closed.'), { text: 'Closed.', template: 'Closed.', choice: CLOSE });
});

await test('a choice replaces an untouched template', () => {
  const untouched = { text: 'Thanks.', template: 'Thanks.', choice: { kind: 'quick', key: 'thanks' } } as const;
  assert.deepEqual(draftWithChoice(untouched, CLOSE, 'Closed.'), { text: 'Closed.', template: 'Closed.', choice: CLOSE });
  assert.deepEqual(draftWithChoice(untouched, { kind: 'comment' }, ''), { text: '', template: '', choice: { kind: 'comment' } });
});

await test('a choice keeps what was typed', () => {
  const typed = { text: 'Thanks. See you.', template: 'Thanks.', choice: { kind: 'quick', key: 'thanks' } } as const;
  assert.deepEqual(draftWithChoice(typed, CLOSE, 'Closed.'), { text: 'Thanks. See you.', template: 'Thanks.', choice: CLOSE });
});
