import assert from 'node:assert/strict';
import test from 'node:test';
import type { WebhookConfiguration } from '@/features/settings/general/webhooks/webhook-settings';
import { sameValue } from '@/features/settings/save/settings-save-model';
import {
  embedColorHex,
  embedTemplateProblems,
  isEmbedTemplateType,
  isValidRoleId,
  isValidWebhookDraft,
  webhookConfigurationOfDraft,
  webhookDraftOf,
  type EditableEmbedField,
  type WebhookDraft,
} from './webhook-draft.ts';

const TEMPLATE = {
  title: 'New {{type}}',
  description: '{{title}}',
  color: '#3498db',
  fields: [
    { name: 'ID', value: '#{{id}}', inline: true },
    { name: 'By', value: '{{submittedBy}}', inline: false },
  ],
};

const STORED: WebhookConfiguration = {
  discordWebhookConfigured: true,
  discordWebhookUrlSuffix: 'abcd',
  replacementWebhookUrl: null,
  discordAdminRoleId: '123456789012345678',
  botName: 'modl Panel',
  avatarUrl: '',
  enabled: true,
  notifications: { newTickets: true, newPunishments: true, auditLogs: false },
  embedTemplates: { newTickets: TEMPLATE, newPunishments: TEMPLATE, auditLogs: TEMPLATE },
};

function withTicketTemplate(draft: WebhookDraft, change: Partial<WebhookDraft['embedTemplates']['newTickets']>): WebhookDraft {
  return { ...draft, embedTemplates: { ...draft.embedTemplates, newTickets: { ...draft.embedTemplates.newTickets, ...change } } };
}

function withTicketFields(draft: WebhookDraft, change: (field: EditableEmbedField) => EditableEmbedField): WebhookDraft {
  return withTicketTemplate(draft, { fields: draft.embedTemplates.newTickets.fields.map(change) });
}

await test('the draft of the same settings is the same draft every time', () => {
  assert.ok(sameValue(webhookDraftOf(STORED), webhookDraftOf(STORED)));
  assert.ok(sameValue(webhookDraftOf(null), webhookDraftOf(null)));
});

await test('field keys are unique across the templates', () => {
  const keys = Object.values(webhookDraftOf(STORED).embedTemplates).flatMap((template) => template.fields.map((field) => field.key));
  assert.equal(keys.length, 6);
  assert.equal(new Set(keys).size, keys.length);
});

await test('an untouched draft gives the stored settings back', () => {
  assert.deepEqual(webhookConfigurationOfDraft(webhookDraftOf(STORED), STORED), STORED);
});

await test('an edit that is undone equals the stored draft', () => {
  const stored = webhookDraftOf(STORED);
  const edited = withTicketFields(stored, (field) => ({ ...field, name: `${field.name}!` }));
  assert.ok(!sameValue(edited, stored));
  const undone = withTicketFields(edited, (field) => ({ ...field, name: field.name.slice(0, -1) }));
  assert.ok(sameValue(undone, webhookDraftOf(STORED)));
});

await test('the stored settings and the defaults are valid', () => {
  assert.ok(isValidWebhookDraft(webhookDraftOf(STORED)));
  assert.ok(isValidWebhookDraft(webhookDraftOf(null)));
});

await test('a color is empty or six hex digits', () => {
  for (const color of ['', '3498db', '#3498DB']) {
    assert.ok(isValidWebhookDraft(withTicketTemplate(webhookDraftOf(STORED), { color })), color);
  }
  for (const color of ['#12', 'red', '#3498dbff', '##3498db']) {
    const draft = withTicketTemplate(webhookDraftOf(STORED), { color });
    assert.deepEqual(embedTemplateProblems(draft.embedTemplates.newTickets), { color: true, fields: new Map() }, color);
    assert.ok(!isValidWebhookDraft(draft), color);
  }
  assert.equal(embedColorHex('3498db'), '#3498db');
  assert.equal(embedColorHex('#12'), null);
});

await test('an empty field name or value is named with its field', () => {
  const draft = withTicketFields(webhookDraftOf(STORED), (field) => (
    field.name === 'ID' ? { ...field, name: '' } : { ...field, value: '' }
  ));
  assert.deepEqual(embedTemplateProblems(draft.embedTemplates.newTickets), {
    color: false,
    fields: new Map([
      ['newTickets-saved-0', { name: true, value: false }],
      ['newTickets-saved-1', { name: false, value: true }],
    ]),
  });
  assert.ok(!isValidWebhookDraft(draft));
});

await test('a role id has at most twenty digits', () => {
  assert.ok(isValidRoleId(''));
  assert.ok(isValidRoleId('1'.repeat(20)));
  for (const roleId of ['1'.repeat(21), '12a', '<@&123>', ' 123']) {
    assert.ok(!isValidRoleId(roleId), roleId);
    assert.ok(!isValidWebhookDraft({ ...webhookDraftOf(STORED), discordAdminRoleId: roleId }), roleId);
  }
});

void test('only the webhook messages themselves are message names', () => {
  assert.ok(isEmbedTemplateType('newTickets'));
  for (const name of ['constructor', 'toString', '']) assert.ok(!isEmbedTemplateType(name), name);
});
