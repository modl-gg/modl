import test from 'node:test';
import assert from 'node:assert/strict';
import { toJson } from '@bufbuild/protobuf';
import { UpdateTicketRequestSchema } from '@proto/modl/v1/ticket_panel_pb.ts';

import { updateTicketRequest, type TicketUpdateInput } from './ticket-wire.ts';

const sentBody = (update: TicketUpdateInput) => toJson(UpdateTicketRequestSchema, updateTicketRequest(update));

await test('a change sends only what was changed', () => {
  assert.deepEqual(sentBody({ locked: false }), { locked: false });
  assert.deepEqual(sentBody({ status: 'Closed', hidden: true }), { status: 'Closed', hidden: true });
});

await test('a reply and a note are sent with the change', () => {
  assert.deepEqual(sentBody({ newReply: { content: 'Closed as resolved', action: 'close' } }), {
    newReply: { content: 'Closed as resolved', action: 'close' },
  });
  assert.deepEqual(sentBody({ newNote: { text: 'Known alt' } }), { newNote: { text: 'Known alt' } });
});
