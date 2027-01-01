import test from 'node:test';
import assert from 'node:assert/strict';
import { AiLimitsSchema, AiTokenPricesSchema } from '@proto/modl/v1/ai_pb.ts';
import { ScreeningLimitsSchema } from '@proto/modl/v1/screening_pb.ts';
import { FormFieldSchema } from '@proto/modl/v1/settings_pb.ts';
import { AddReplyRequestSchema, CreateTicketRequestSchema, TicketAssigneesSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { SaveTranscriptionConnectionRequestSchema } from '@proto/modl/v1/transcription_pb.ts';

import { inclusiveRangeOf, maxItemLengthOf, maxItemsOf, maxLengthOf, maxNumberOf, patternOf } from './proto-bounds.ts';

await test('each reader returns the rule the message declares', () => {
  assert.equal(maxLengthOf(AddReplyRequestSchema.field.content), 4_000);
  assert.equal(patternOf(CreateTicketRequestSchema.field.creatorName).source, '^[A-Za-z0-9_]{1,16}$');
  assert.equal(maxItemsOf(TicketAssigneesSchema.field.names), 20);
  assert.equal(maxItemLengthOf(FormFieldSchema.field.options), 256);
  assert.equal(maxNumberOf(AiTokenPricesSchema.field.inputPerMillionTokens), 1_000_000);
});

await test('a range is read from 32 and 64 bit fields', () => {
  assert.deepEqual(inclusiveRangeOf(AiLimitsSchema.field.maxOutputTokens), { min: 256, max: 32_768 });
  assert.deepEqual(inclusiveRangeOf(ScreeningLimitsSchema.field.linesPerDay), { min: 1, max: 100_000_000 });
});

await test('a missing rule names its message, field, and rule', () => {
  assert.throws(() => maxLengthOf(FormFieldSchema.field.required), { message: 'modl.v1.FormField.required declares no max_len rule' });
  assert.throws(() => patternOf(FormFieldSchema.field.label), { message: 'modl.v1.FormField.label declares no pattern rule' });
  assert.throws(() => maxItemsOf(FormFieldSchema.field.label), { message: 'modl.v1.FormField.label declares no max_items rule' });
  assert.throws(() => maxItemLengthOf(SaveTranscriptionConnectionRequestSchema.field.languages), {
    message: 'modl.v1.SaveTranscriptionConnectionRequest.languages declares no items max_len rule',
  });
  assert.throws(() => inclusiveRangeOf(FormFieldSchema.field.order), { message: 'modl.v1.FormField.order declares no gte and lte rule' });
  assert.throws(() => maxNumberOf(AiLimitsSchema.field.callsPerHour), { message: 'modl.v1.AiLimits.calls_per_hour declares no lte rule' });
});
