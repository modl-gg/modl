import test from 'node:test';
import assert from 'node:assert/strict';
import { MutationObserver, QueryClient } from '@tanstack/react-query';

import type { PanelTicket } from '@/features/ticket/tickets';
import {
  isOnlyPendingTicketChange,
  pendingNote,
  pendingReply,
  TICKET_CHANGE_MUTATION_KEY,
  withOutgoingReplies,
  withoutTag,
  withPendingUpdate,
  withTag,
} from './ticket-pending-update.ts';

const NOW = Date.UTC(2026, 5, 15, 14);

const TICKET: PanelTicket = {
  id: 'REPORT-1',
  type: 'player',
  subject: 'Griefing',
  status: 'Open',
  locked: false,
  hidden: false,
  creatorName: 'Alex',
  creatorUuid: '',
  creatorEmail: undefined,
  emailAuthEnabled: false,
  reportedBy: 'Alex',
  reportedPlayer: 'Steve',
  reportedPlayerUuid: '',
  date: NOW,
  messages: [],
  notes: [],
  tags: ['spam'],
  assignedTo: [],
  chatMessages: [],
  aiAnalysis: null,
  replayUrl: '',
  media: [],
  publicUrl: '',
  publicAccessKey: null,
  appealPunishmentId: undefined,
  appealPlayerUuid: undefined,
  automod: false,
  automated: false,
};

function startChange(client: QueryClient, id: string): () => Promise<void> {
  let finish: () => void = () => undefined;
  const answered = new Promise<void>((resolve) => { finish = resolve; });
  const change = new MutationObserver(client, {
    mutationKey: TICKET_CHANGE_MUTATION_KEY,
    mutationFn: async (variables: { id: string }) => {
      await answered;
      return variables.id;
    },
  }).mutate({ id });
  return async () => {
    finish();
    await change;
  };
}

await test('undoing a failed tag keeps the tag of another change that is still on its way', () => {
  const shown = withTag(withTag(TICKET, 'first'), 'second');
  assert.deepEqual(withoutTag(shown, 'first').tags, ['spam', 'second']);
});

await test('undoing a failed tag keeps a tag that another person added in the meantime', () => {
  const shown = withTag(TICKET, 'mine');
  const refreshed = { ...shown, tags: ['spam', 'theirs', 'mine'] };
  assert.deepEqual(withoutTag(refreshed, 'mine').tags, ['spam', 'theirs']);
});

await test('a tag is never listed twice, and undoing a removal puts it back', () => {
  assert.deepEqual(withTag(TICKET, 'spam').tags, ['spam']);
  assert.deepEqual(withTag(withoutTag(TICKET, 'spam'), 'spam').tags, ['spam']);
});

await test('only changes of the same ticket count as pending beside this one', async () => {
  const client = new QueryClient();
  const finishFirst = startChange(client, 'REPORT-1');
  const finishOther = startChange(client, 'REPORT-2');
  assert.equal(isOnlyPendingTicketChange(client, 'REPORT-1'), true);

  const finishSecond = startChange(client, 'REPORT-1');
  assert.equal(isOnlyPendingTicketChange(client, 'REPORT-1'), false);
  assert.equal(isOnlyPendingTicketChange(client, 'REPORT-2'), true);

  await finishFirst();
  assert.equal(isOnlyPendingTicketChange(client, 'REPORT-1'), true);
  await Promise.all([finishSecond(), finishOther()]);
  client.clear();
});

await test('a pending update changes only what was sent', () => {
  const closed = withPendingUpdate(TICKET, { status: 'Closed', locked: true }, 'Moderator', NOW);
  assert.deepEqual(closed, { ...TICKET, status: 'Closed', locked: true });
});

await test('a pending reply and note are shown under the name of their author', () => {
  const attachment = { url: '/files/log.txt', fileName: 'log.txt', fileType: 'text/plain', fileSize: 12 };
  const shownAttachment = { url: '/files/log.txt', fileName: 'log.txt', fileType: 'text/plain' };
  assert.deepEqual(pendingReply({ id: 'r1', content: 'On it', attachments: [attachment] }, 'Moderator', NOW), {
    id: 'r1',
    name: 'Moderator',
    avatar: '',
    content: 'On it',
    type: 'staff',
    created: NOW,
    staff: true,
    action: '',
    attachments: [shownAttachment],
    isPending: true,
  });
  assert.deepEqual(pendingNote({ text: 'Known alt', attachments: [attachment] }, 'Moderator', NOW), {
    text: 'Known alt',
    issuerName: 'Moderator',
    date: NOW,
    attachments: [shownAttachment],
  });
});

await test('a reply on its way stays below the loaded messages until they contain it', () => {
  const sending = pendingReply({ id: 'r1', content: 'On it' }, 'Moderator', NOW);
  const stored = { ...sending, isPending: false };
  assert.deepEqual(withOutgoingReplies([], [sending]), [sending]);
  assert.deepEqual(withOutgoingReplies([stored], [sending]), [stored]);
  assert.deepEqual(withOutgoingReplies([stored], []), [stored]);
});
