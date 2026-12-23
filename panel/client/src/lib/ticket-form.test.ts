import test from 'node:test';
import assert from 'node:assert/strict';
import type { TicketFormField, TicketFormSettings } from '../types/forms.ts';
import type { PublishedTicketForms } from '../hooks/data/ticket-forms.ts';
import {
  EMAIL_FIELD_ORDER,
  firstMissingRequiredField,
  insertFieldAtOrder,
  ticketEmailField,
  ticketFormFor,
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

function publishedForm(label: string): TicketFormSettings {
  return { fields: [field(label, 'text')], sections: [] };
}

const bugForm = publishedForm('bug');
const supportForm = publishedForm('support');
const applicationForm = publishedForm('application');
const playerForm = publishedForm('player');
const chatForm = publishedForm('chat');

const published: PublishedTicketForms = {
  bug: bugForm,
  support: supportForm,
  application: applicationForm,
  player: playerForm,
  chat: chatForm,
};

await test('each published category gets its own form', () => {
  assert.equal(ticketFormFor(published, 'bug'), bugForm);
  assert.equal(ticketFormFor(published, 'support'), supportForm);
  assert.equal(ticketFormFor(published, 'application'), applicationForm);
  assert.equal(ticketFormFor(published, 'player'), playerForm);
  assert.equal(ticketFormFor(published, 'chat'), chatForm);
});

await test('aliases and stored names resolve to the form of their category', () => {
  assert.equal(ticketFormFor(published, 'staff'), applicationForm);
  assert.equal(ticketFormFor(published, 'apply'), applicationForm);
  assert.equal(ticketFormFor(published, 'staff_application'), applicationForm);
  assert.equal(ticketFormFor(published, 'bug_report'), bugForm);
  assert.equal(ticketFormFor(published, 'general_support'), supportForm);
  assert.equal(ticketFormFor(published, 'player_report'), playerForm);
  assert.equal(ticketFormFor(published, ' Chat_Report '), chatForm);
});

await test('appeals have no published ticket form', () => {
  assert.equal(ticketFormFor(published, 'appeal'), null);
  assert.equal(ticketFormFor(published, 'ban_appeal'), null);
});

await test('an unknown ticket type has no form', () => {
  assert.equal(ticketFormFor(published, 'feedback'), null);
  assert.equal(ticketFormFor(published, 'report'), null);
  assert.equal(ticketFormFor(published, ''), null);
});

await test('a category whose form is not published has no form', () => {
  assert.equal(ticketFormFor({ bug: bugForm }, 'support'), null);
  assert.equal(ticketFormFor({ bug: bugForm }, 'bug'), bugForm);
});

await test('forms that have not loaded give no form for any type', () => {
  assert.equal(ticketFormFor(undefined, 'bug'), null);
  assert.equal(ticketFormFor(undefined, 'staff'), null);
  assert.equal(ticketFormFor(undefined, 'feedback'), null);
});
