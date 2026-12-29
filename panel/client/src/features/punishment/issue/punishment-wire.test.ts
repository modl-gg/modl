import test from 'node:test';
import assert from 'node:assert/strict';
import { toJson } from '@bufbuild/protobuf';
import { PanelAddModificationRequestSchema, PanelCreatePunishmentRequestSchema } from '@proto/modl/v1/punishment_panel_pb.ts';

import type { PunishmentApplicationRequest } from './punishment-request.ts';
import { createPunishmentRequest, modificationRequest, punishmentDataJson } from './punishment-wire.ts';
import type { TicketAttachmentInput } from '@/features/ticket/messages/ticket-attachments.ts';

const ATTACHMENT: TicketAttachmentInput = { url: '/files/log.txt', fileName: 'log.txt', fileType: 'text/plain', fileSize: 12 };

const MINIMAL_REQUEST: PunishmentApplicationRequest = {
  typeOrdinal: 8,
  notes: [],
  evidence: [],
  attachedTicketIds: [],
  data: { silent: false },
};

await test('a punishment without optional values sends only its type and its data', () => {
  assert.deepEqual(toJson(PanelCreatePunishmentRequestSchema, createPunishmentRequest(MINIMAL_REQUEST, undefined)), {
    typeOrdinal: 8,
    data: { silent: false },
  });
});

await test('a punishment sends its duration as whole milliseconds, its evidence, and the reply to the report', () => {
  const request = createPunishmentRequest({
    ...MINIMAL_REQUEST,
    reason: 'Griefing',
    duration: 86_400_000.6,
    notes: [{ text: 'Second time' }],
    evidence: [{ text: 'log.txt', type: 'file', fileUrl: '/files/log.txt', fileName: 'log.txt', fileType: 'text/plain', fileSize: 12 }],
    attachedTicketIds: ['REPORT-1'],
    data: { silent: true, altBlocking: true },
  }, { ticketId: 'REPORT-1', reply: { content: 'Thank you', action: 'Accepted', attachments: [ATTACHMENT] } });

  assert.deepEqual(toJson(PanelCreatePunishmentRequestSchema, request), {
    typeOrdinal: 8,
    reason: 'Griefing',
    duration: '86400000',
    notes: [{ text: 'Second time' }],
    evidence: [{ text: 'log.txt', type: 'file', fileUrl: '/files/log.txt', fileName: 'log.txt', fileType: 'text/plain', fileSize: '12' }],
    attachedTicketIds: ['REPORT-1'],
    data: { silent: true, altBlocking: true },
    reportReply: { ticketId: 'REPORT-1', reply: { content: 'Thank you', action: 'Accepted', attachments: [ATTACHMENT] } },
  });
});

await test('options that were not chosen are left out of the punishment data', () => {
  assert.deepEqual(
    punishmentDataJson({ silent: false, altBlocking: undefined, wipeAfterExpiry: undefined, voiceMute: false, linkedBanId: 'BAN-1' }),
    { silent: false, voiceMute: false, linkedBanId: 'BAN-1' },
  );
});

await test('a pardon sends no duration, reply, or ticket', () => {
  assert.deepEqual(toJson(PanelAddModificationRequestSchema, modificationRequest({ modificationType: 'MANUAL_PARDON', reason: 'Mistake' })), {
    type: 'MANUAL_PARDON',
    reason: 'Mistake',
  });
});

await test('a change to a permanent length sends zero, which is not the same as no length', () => {
  assert.deepEqual(toJson(PanelAddModificationRequestSchema, modificationRequest({ modificationType: 'MANUAL_DURATION_CHANGE', newDurationMs: 0 })), {
    type: 'MANUAL_DURATION_CHANGE',
    effectiveDuration: '0',
  });
});

await test('an appeal decision names its ticket and carries the reply', () => {
  assert.deepEqual(toJson(PanelAddModificationRequestSchema, modificationRequest({
    modificationType: 'APPEAL_DURATION_CHANGE',
    newDurationMs: 3_600_000,
    appealTicketId: 'APPEAL-1',
    appealReply: { content: 'Reduced', action: 'Reduced' },
  })), {
    type: 'APPEAL_DURATION_CHANGE',
    effectiveDuration: '3600000',
    appealTicketId: 'APPEAL-1',
    appealReply: { content: 'Reduced', action: 'Reduced' },
  });
});
