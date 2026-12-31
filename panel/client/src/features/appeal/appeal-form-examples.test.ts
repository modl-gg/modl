import test from 'node:test';
import assert from 'node:assert/strict';
import { requestedFields } from '@/features/form/form-definition.ts';
import { z } from '@/lib/zod.ts';
import { formExamples } from '../../../../test-support/form-examples.ts';
import {
  appealFieldDefaults,
  appealFieldSchemas,
  appealSubmission,
  parseAppealFormSettings,
  type AppealFormValues,
  type AppealValidationMessages,
} from './appeal-form.ts';

const messages: AppealValidationMessages = {
  required: () => 'required',
  tooShort: () => 'too short',
  mustBeChecked: () => 'must be checked',
  selectAtLeastOne: () => 'select one',
  explanationTooShort: () => 'too short',
};

function uploadFor(fieldId: string) {
  return [{ id: fieldId, url: `/media/${fieldId}.png`, key: fieldId, fileName: 'proof.png', fileType: 'image/png', fileSize: 12 }];
}

for (const example of formExamples().appeals) {
  await test(`the appeal page agrees with the server: ${example.name}`, () => {
    const parsed = parseAppealFormSettings(example.form);
    const form = { ...parsed, fields: requestedFields(parsed.fields, example.visitorStorageFull) };
    const values: AppealFormValues = {
      ...appealFieldDefaults(form.fields),
      ...example.answers,
      ...Object.fromEntries(example.files.map((fieldId) => [fieldId, uploadFor(fieldId)])),
      banId: 'ABC123',
      email: '',
    };

    const issues = z.object(appealFieldSchemas(form, values, messages)).safeParse(values).error?.issues ?? [];

    assert.deepEqual([...new Set(issues.map((issue) => String(issue.path[0])))], example.refused ?? []);
    if (example.accepted !== undefined) {
      const submission = appealSubmission(form, values);
      assert.deepEqual(submission.additionalData, example.accepted);
      assert.deepEqual(submission.attachments.map((file) => file['fieldId']), example.files);
    }
  });
}
