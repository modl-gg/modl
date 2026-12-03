import test from 'node:test';
import assert from 'node:assert/strict';
import type { TicketFormField, TicketFormSettings } from '../types/forms.ts';
import {
  EMAIL_FIELD_ORDER,
  firstMissingRequiredField,
  insertFieldAtOrder,
  ticketEmailField,
  ticketFormSubmission,
  visibleFileUploadFields,
  visibleTicketSections,
} from './ticket-form.ts';

function field(id: string, type: TicketFormField['type'], overrides: Partial<TicketFormField> = {}): TicketFormField {
  return { id, type, label: id, required: false, order: 0, ...overrides };
}

const form: TicketFormSettings = {
  fields: [
    field('kind', 'dropdown', { options: ['Bug', 'Idea'], optionSectionMapping: { Bug: 'bug' } }),
    field('agree', 'checkbox', { optionSectionMapping: { checked: 'legal' } }),
    field('areas', 'checkboxes', { options: ['Chat', 'Combat'], optionSectionMapping: { Combat: 'combat' } }),
    field('steps', 'textarea', { required: true, sectionId: 'bug' }),
    field('video', 'file_upload', { sectionId: 'bug' }),
    field('idea', 'textarea', { required: true, sectionId: 'idea' }),
  ],
  sections: [
    { id: 'always', title: 'Always', order: 0 },
    { id: 'bug', title: 'Bug', order: 1, hideByDefault: true },
    { id: 'idea', title: 'Idea', order: 2, showIfFieldId: 'kind', showIfValues: ['Idea'] },
    { id: 'legal', title: 'Legal', order: 3, hideByDefault: true },
    { id: 'combat', title: 'Combat', order: 4, hideByDefault: true },
    { id: 'orphan', title: 'Orphan', order: 5, showIfFieldId: 'kind' },
  ],
};

await test('unanswered forms show only unconditional sections', () => {
  assert.deepEqual([...visibleTicketSections(form, {})], ['always']);
});

await test('a chosen option shows its mapped section and its conditional section', () => {
  assert.deepEqual([...visibleTicketSections(form, { kind: 'Bug' })], ['always', 'bug']);
  assert.deepEqual([...visibleTicketSections(form, { kind: 'Idea' })], ['always', 'idea']);
});

await test('a checked box uses the legacy checked mapping and checkboxes map each option', () => {
  assert.deepEqual([...visibleTicketSections(form, { agree: 'true', areas: 'Chat,Combat' })], ['always', 'legal', 'combat']);
  assert.deepEqual([...visibleTicketSections(form, { agree: 'false', areas: 'Chat' })], ['always']);
});

await test('answers typed into a section that was hidden again are not submitted', () => {
  const formData = {
    kind: 'Idea',
    steps: 'typed while the bug section was shown',
    idea: 'Add pets',
    areas: 'Chat',
    video: 'leftover',
    email: 'player@example.com',
    emailAuthEnabled: 'true',
  };

  const submission = ticketFormSubmission(form.fields, formData, visibleTicketSections(form, formData));

  assert.deepEqual(submission.formData, {
    kind: 'Idea',
    idea: 'Add pets',
    areas: 'Chat',
    email: 'player@example.com',
    emailAuthEnabled: 'true',
  });
  assert.deepEqual(submission.fieldLabels, { kind: 'kind', idea: 'idea', areas: 'areas' });
});

await test('answers in a shown section are submitted and uploads never are', () => {
  const formData = { kind: 'Bug', steps: 'Jump twice', video: 'leftover' };

  const submission = ticketFormSubmission(form.fields, formData, visibleTicketSections(form, formData));

  assert.deepEqual(submission.formData, { kind: 'Bug', steps: 'Jump twice' });
});

await test('required fields and uploads in hidden sections are skipped', () => {
  const ideaSections = visibleTicketSections(form, { kind: 'Idea' });
  assert.equal(firstMissingRequiredField(form.fields, ideaSections, { kind: 'Idea' })?.id, 'idea');
  assert.deepEqual(visibleFileUploadFields(form.fields, ideaSections), []);

  const bugSections = visibleTicketSections(form, { kind: 'Bug' });
  assert.equal(firstMissingRequiredField(form.fields, bugSections, { kind: 'Bug' })?.id, 'steps');
  assert.deepEqual(visibleFileUploadFields(form.fields, bugSections).map((upload) => upload.id), ['video']);
});

const orderedFields: readonly TicketFormField[] = [
  field('first', 'text', { order: 0 }),
  field('second', 'text', { order: 1 }),
  field('third', 'text', { order: 2 }),
  field('details', 'textarea', { order: 0, sectionId: 'bug' }),
  field('steps', 'textarea', { order: 1, sectionId: 'bug' }),
];

const unsectionedIds = (fields: readonly TicketFormField[]) =>
  fields.filter((entry) => entry.sectionId === undefined).map((entry) => entry.id);

const sectionedOrders = (fields: readonly TicketFormField[]) =>
  fields.filter((entry) => entry.sectionId !== undefined).map((entry) => [entry.id, entry.order]);

await test('an inserted field lands at the order it asks for among the unsectioned fields', () => {
  const inserted = (order: number) => insertFieldAtOrder(orderedFields, field('email', 'text', { order }));

  assert.deepEqual(unsectionedIds(inserted(0)), ['email', 'first', 'second', 'third']);
  assert.deepEqual(unsectionedIds(inserted(1)), ['first', 'email', 'second', 'third']);
  assert.deepEqual(unsectionedIds(inserted(2)), ['first', 'second', 'email', 'third']);
  assert.deepEqual(unsectionedIds(inserted(9)), ['first', 'second', 'third', 'email']);
});

await test('inserting an unsectioned field keeps the orders of sectioned fields', () => {
  assert.deepEqual(sectionedOrders(insertFieldAtOrder(orderedFields, field('email', 'text', { order: 0 }))), [
    ['details', 0],
    ['steps', 1],
  ]);
});

await test('the email field is the second unsectioned field', () => {
  const email = ticketEmailField('Email', 'Where we reply', false);
  assert.equal(email.order, EMAIL_FIELD_ORDER);
  assert.deepEqual(unsectionedIds(insertFieldAtOrder(orderedFields, email)), ['first', 'email', 'second', 'third']);
});
