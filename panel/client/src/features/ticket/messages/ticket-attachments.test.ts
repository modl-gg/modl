import test from 'node:test';
import assert from 'node:assert/strict';
import { ticketAttachmentInput, ticketAttachmentStructs, type UploadedTicketAttachment } from './ticket-attachments.ts';

const uploaded: UploadedTicketAttachment = {
  id: 'modl_instance/tickets/SUPPORT-1/359fd656-e441-4cd8-9732-40aee64bbf71-notes.txt',
  url: '/v1/storage/modl_instance/tickets/SUPPORT-1/359fd656-e441-4cd8-9732-40aee64bbf71-notes.txt',
  key: 'modl_instance/tickets/SUPPORT-1/359fd656-e441-4cd8-9732-40aee64bbf71-notes.txt',
  fileName: 'notes.txt',
  fileType: 'text/plain',
  fileSize: 24,
  uploadedAt: '2026-06-15T14:00:00.000Z',
};

void test('an uploaded attachment keeps the name, type, and size the player chose', () => {
  const [sent] = ticketAttachmentStructs([ticketAttachmentInput(uploaded)]);

  assert.deepEqual(sent, {
    id: uploaded.id,
    url: uploaded.url,
    key: uploaded.key,
    fileName: 'notes.txt',
    fileType: 'text/plain',
    fileSize: 24,
    uploadedAt: '2026-06-15T14:00:00.000Z',
  });
});

void test('attachment structs are copies, so the request never shares the draft objects', () => {
  const input = ticketAttachmentInput(uploaded);
  const [sent] = ticketAttachmentStructs([input]);

  assert.notEqual(sent, input);
  assert.deepEqual(ticketAttachmentStructs(), []);
});
