import test from 'node:test';
import assert from 'node:assert/strict';
import { create } from '@bufbuild/protobuf';
import {
  AcknowledgementRequirementSchema,
  ProcessingAcknowledgementKind,
  ProcessingAcknowledgementSchema,
} from '@proto/modl/v1/settings_pb.ts';
import { acknowledgementInputs, acknowledgementRequest, holdsAcknowledgement, toAcknowledgements, toRequirements } from './acknowledgements.ts';

const requirements = toRequirements([
  create(AcknowledgementRequirementSchema, { kind: ProcessingAcknowledgementKind.PROVIDER_TRAINING, textRevision: 2 }),
]);

await test('an acknowledgement holds only for its subject and at the published revision', () => {
  const recorded = toAcknowledgements([
    create(ProcessingAcknowledgementSchema, { kind: ProcessingAcknowledgementKind.PROVIDER_TRAINING, textRevision: 2, subject: 'groq' }),
    create(ProcessingAcknowledgementSchema, { kind: ProcessingAcknowledgementKind.PROVIDER_TRAINING, textRevision: 1, subject: 'mistral' }),
  ]);

  assert.equal(holdsAcknowledgement(recorded, requirements, 'providerTraining', 'groq'), true);
  assert.equal(holdsAcknowledgement(recorded, requirements, 'providerTraining', 'mistral'), false);
  assert.equal(holdsAcknowledgement(recorded, requirements, 'providerTraining', 'openai'), false);
  assert.equal(holdsAcknowledgement(recorded, {}, 'providerTraining', 'groq'), false);
});

await test('an acknowledgement recorded at a later revision than the published one does not hold', () => {
  const recorded = toAcknowledgements([
    create(ProcessingAcknowledgementSchema, { kind: ProcessingAcknowledgementKind.PROVIDER_TRAINING, textRevision: 3, subject: 'groq' }),
  ]);

  assert.equal(holdsAcknowledgement(recorded, requirements, 'providerTraining', 'groq'), false);
});

await test('an input echoes the revision the server published', () => {
  const [input] = acknowledgementInputs([acknowledgementRequest(requirements, 'providerTraining', 'mistral')]);

  assert.equal(input?.textRevision, 2);
  assert.equal(input.subject, 'mistral');
  assert.equal(input.kind, ProcessingAcknowledgementKind.PROVIDER_TRAINING);
});
