import test from 'node:test';
import assert from 'node:assert/strict';
import { TICKET_FORM_FIELD_TYPES, type TicketFormField, type TicketFormSettings } from '@/features/form/forms.ts';
import { appealFormFieldSchema, requestedFields, validEntries } from '@/features/form/form-definition.ts';
import { formExamples } from '../../../../../test-support/form-examples.ts';
import {
  EMAIL_AUTH_FIELD_ID,
  EMAIL_FIELD_ID,
  ticketEmailField,
  ticketFormSubmission,
  validateTicketForm,
  type TicketFormValidation,
} from './ticket-form.ts';
import { isValidEmail } from './email-validation.ts';
import { resolveTicketEmailPolicy } from './ticket-email-policy.ts';

const fieldSchema = appealFormFieldSchema(TICKET_FORM_FIELD_TYPES);

function refusedField(validation: TicketFormValidation): string | undefined {
  switch (validation.kind) {
    case 'valid':
      return undefined;
    case 'missingField':
      return validation.field.id;
    case 'invalidEmail':
    case 'emailAuthNeedsEmail':
      return EMAIL_FIELD_ID;
  }
}

for (const example of formExamples().tickets) {
  await test(`the ticket page agrees with the server: ${example.name}`, () => {
    const form: TicketFormSettings = { ...example.form, fields: requestedFields(validEntries<TicketFormField>(fieldSchema, example.form.fields), example.visitorStorageFull) };
    const formData = {
      ...example.answers,
      ...Object.fromEntries(example.files.map((fieldId) => [fieldId, 'proof.png'])),
      [EMAIL_FIELD_ID]: example.email,
      [EMAIL_AUTH_FIELD_ID]: String(example.emailAuth),
    };
    const policy = resolveTicketEmailPolicy(form, example.emailDelivery);

    const validation = validateTicketForm(form, formData, policy, ticketEmailField('Email', '', policy.emailRequired));

    assert.equal(refusedField(validation), example.refused?.[0]);
    if (validation.kind === 'valid') {
      assert.deepEqual(ticketFormSubmission(form, formData, validation.visibleSections), example.accepted);
      assert.equal(validation.email ?? undefined, example.keptEmail);
      assert.equal(validation.emailAuthSelected, example.emailCodes);
    }
  });
}

await test('the ticket page takes the same email addresses as the server', () => {
  const { accepted, refused } = formExamples().emails;

  assert.deepEqual(accepted.filter((address) => !isValidEmail(address)), []);
  assert.deepEqual(refused.filter((address) => isValidEmail(address)), []);
});
