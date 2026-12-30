import test from 'node:test';
import assert from 'node:assert/strict';

import {
  PERMISSIONS,
  aiDecisionAccess,
  canAttachTicketsAtCreation,
  canListenToVoice,
  canViewPlayers,
  dashboardFeedAccess,
  playerProfileAccess,
  punishmentApplyPermission,
  ticketConversationAccess,
  ticketNoteAccess,
} from './permissions.ts';

await test('view, modify or any apply permission views players', () => {
  for (const granted of ['punishment.view', 'punishment.modify', 'punishment.apply.7']) {
    assert.equal(canViewPlayers(['ticket.view.all', granted]), true, granted);
  }
});

await test('other permissions do not view players', () => {
  assert.equal(canViewPlayers([]), false);
  assert.equal(canViewPlayers([
    PERMISSIONS.PLAYER_NOTE,
    PERMISSIONS.PLAYER_WARN,
    PERMISSIONS.PUNISHMENT_MODIFY_NOTE,
    PERMISSIONS.PUNISHMENT_MODIFY_PARDON,
    PERMISSIONS.TICKET_VIEW_ALL,
  ]), false);
});

await test('each dashboard feed needs the dashboard permission plus the permission for its content', () => {
  const dashboard = PERMISSIONS.ADMIN_AUDIT_VIEW_DASHBOARD;
  assert.deepEqual(dashboardFeedAccess([dashboard]), { assignedTicketUpdates: false, tickets: false, punishments: false });
  assert.deepEqual(dashboardFeedAccess([dashboard, PERMISSIONS.TICKET_VIEW_ALL]), { assignedTicketUpdates: true, tickets: true, punishments: false });
  assert.deepEqual(dashboardFeedAccess([dashboard, 'punishment.apply.3']), { assignedTicketUpdates: false, tickets: false, punishments: true });
  assert.deepEqual(dashboardFeedAccess([PERMISSIONS.TICKET_VIEW_ALL, PERMISSIONS.PUNISHMENT_VIEW]), { assignedTicketUpdates: true, tickets: false, punishments: false });
});

await test('the assigned ticket updates card needs only the ticket view permission', () => {
  assert.equal(dashboardFeedAccess([]).assignedTicketUpdates, false);
  assert.equal(dashboardFeedAccess([PERMISSIONS.TICKET_REPLY_ALL, PERMISSIONS.TICKET_CLOSE_ALL]).assignedTicketUpdates, false);
  assert.equal(dashboardFeedAccess([PERMISSIONS.TICKET_VIEW_ALL]).assignedTicketUpdates, true);
});

await test('the player tickets feed needs the ticket view permission', () => {
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_VIEW, PERMISSIONS.PUNISHMENT_MODIFY], true, false, false).tickets, false);
  assert.equal(playerProfileAccess([PERMISSIONS.TICKET_REPLY_ALL, PERMISSIONS.TICKET_CLOSE_ALL], true, false, false).tickets, false);
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_VIEW, PERMISSIONS.TICKET_VIEW_ALL], false, false, false).tickets, true);
});

await test('the punish tab needs a punishment type the staff member can apply', () => {
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_VIEW], false, false, false).punish, false);
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_VIEW], true, false, false).punish, true);
});

await test('ticket notes need their own permissions, not the ticket view and reply permissions', () => {
  assert.deepEqual(ticketNoteAccess([PERMISSIONS.TICKET_VIEW_ALL, PERMISSIONS.TICKET_REPLY_ALL]), { canView: false, canAdd: false });
  assert.deepEqual(ticketNoteAccess([PERMISSIONS.TICKET_VIEW_ALL, PERMISSIONS.TICKET_VIEW_ALL_NOTES]), { canView: true, canAdd: false });
  assert.deepEqual(ticketNoteAccess([PERMISSIONS.TICKET_REPLY_ALL_NOTES]), { canView: false, canAdd: true });
});

await test('attaching tickets to a new punishment needs both the link and the ticket status permissions', () => {
  assert.equal(canAttachTicketsAtCreation([]), false);
  assert.equal(canAttachTicketsAtCreation([PERMISSIONS.PUNISHMENT_MODIFY_TICKETS]), false);
  assert.equal(canAttachTicketsAtCreation([PERMISSIONS.TICKET_CLOSE_ALL]), false);
  assert.equal(canAttachTicketsAtCreation([PERMISSIONS.PUNISHMENT_MODIFY_TICKETS, PERMISSIONS.TICKET_CLOSE_ALL]), true);
});

await test('applying an AI suggestion needs the ticket status permission and the type of the suggestion', () => {
  const suggestion = { suggestedType: 8, punished: false };
  assert.equal(aiDecisionAccess([PERMISSIONS.TICKET_CLOSE_ALL, punishmentApplyPermission(8)], suggestion).apply, true);
  assert.equal(aiDecisionAccess([PERMISSIONS.TICKET_CLOSE_ALL, punishmentApplyPermission(9)], suggestion).apply, false);
  assert.equal(aiDecisionAccess([punishmentApplyPermission(8)], suggestion).apply, false);
  assert.equal(aiDecisionAccess([PERMISSIONS.TICKET_CLOSE_ALL, punishmentApplyPermission(8)], { ...suggestion, suggestedType: null }).apply, false);
});

await test('dismissing an automated punishment also needs the pardon permission', () => {
  const replies = [PERMISSIONS.TICKET_REPLY_ALL];
  assert.equal(aiDecisionAccess(replies, { suggestedType: 8, punished: false }).dismiss, true);
  assert.equal(aiDecisionAccess(replies, { suggestedType: 8, punished: true }).dismiss, false);
  assert.equal(aiDecisionAccess([...replies, PERMISSIONS.PUNISHMENT_MODIFY_PARDON], { suggestedType: 8, punished: true }).dismiss, true);
  assert.equal(aiDecisionAccess([PERMISSIONS.PUNISHMENT_MODIFY], { suggestedType: 8, punished: true }).confirm, true);
});

await test('the voice data tab is only for the super admin', () => {
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_MODIFY], true, false, false).voiceData, false);
  assert.equal(playerProfileAccess([], false, true, false).voiceData, true);
});

await test('the voice log tab needs its own permission and access to players', () => {
  assert.equal(playerProfileAccess([PERMISSIONS.STAFF_VOICELOGS, PERMISSIONS.PUNISHMENT_VIEW], false, false, false).voiceLogs, true);
  assert.equal(playerProfileAccess([PERMISSIONS.STAFF_VOICELOGS], false, false, false).voiceLogs, false);
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_VIEW], false, true, false).voiceLogs, false);
});

await test('listening to voice clips needs the listen permission and access to players', () => {
  assert.equal(canListenToVoice([PERMISSIONS.VOICE_LISTEN, PERMISSIONS.PUNISHMENT_VIEW]), true);
  assert.equal(canListenToVoice([PERMISSIONS.VOICE_LISTEN]), false);
  assert.equal(canListenToVoice([PERMISSIONS.PUNISHMENT_VIEW]), false);
});

await test('replying needs the reply permission and reopening also the close permission', () => {
  assert.deepEqual(ticketConversationAccess([PERMISSIONS.TICKET_VIEW_ALL]), { canReply: false, canReopen: false });
  assert.deepEqual(ticketConversationAccess([PERMISSIONS.TICKET_VIEW_ALL, PERMISSIONS.TICKET_REPLY_ALL]), { canReply: true, canReopen: false });
  assert.deepEqual(ticketConversationAccess([PERMISSIONS.TICKET_CLOSE_ALL]), { canReply: false, canReopen: false });
  assert.deepEqual(ticketConversationAccess([PERMISSIONS.TICKET_REPLY_ALL, PERMISSIONS.TICKET_CLOSE_ALL]), { canReply: true, canReopen: true });
});

await test('watching voice chat needs its permission and live voice moderation to be on', () => {
  assert.equal(playerProfileAccess([PERMISSIONS.VOICE_WATCH], false, false, true).voiceWatch, true);
  assert.equal(playerProfileAccess([PERMISSIONS.VOICE_WATCH], false, false, false).voiceWatch, false);
  assert.equal(playerProfileAccess([PERMISSIONS.PUNISHMENT_VIEW], false, true, true).voiceWatch, false);
});
