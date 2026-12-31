import {
  EMPTY_WEBHOOK_EMBED_TEMPLATES,
  type WebhookConfiguration,
  type WebhookEmbedFieldConfig,
  type WebhookEmbedTemplateConfig,
  type WebhookEmbedTemplatesConfig,
} from '@/features/settings/general/webhooks/webhook-settings';

export type EmbedTemplateType = keyof WebhookEmbedTemplatesConfig;

export interface EditableEmbedField extends WebhookEmbedFieldConfig {
  key: string;
}

export interface EditableEmbedTemplate extends Omit<WebhookEmbedTemplateConfig, 'fields'> {
  fields: EditableEmbedField[];
}

export interface WebhookDraft extends Pick<WebhookConfiguration, 'replacementWebhookUrl' | 'discordAdminRoleId' | 'botName' | 'avatarUrl' | 'enabled' | 'notifications'> {
  embedTemplates: Record<EmbedTemplateType, EditableEmbedTemplate>;
}

interface EmbedFieldProblems {
  readonly name: boolean;
  readonly value: boolean;
}

export interface EmbedTemplateProblems {
  readonly color: boolean;
  readonly fields: ReadonlyMap<string, EmbedFieldProblems>;
}

export const DEFAULT_BOT_NAME = 'modl Panel';

export const DEFAULT_EMBED_COLOR = '#3498db';

const ROLE_ID_PATTERN = /^[0-9]{0,20}$/;

const EMBED_COLOR_PATTERN = /^#?([0-9a-fA-F]{6})$/;

function toEditableEmbedTemplate(type: EmbedTemplateType, template: WebhookEmbedTemplateConfig): EditableEmbedTemplate {
  return {
    ...template,
    fields: template.fields.map((field, index) => ({ ...field, key: `${type}-saved-${String(index)}` })),
  };
}

function toEditableTemplates(templates: WebhookEmbedTemplatesConfig): WebhookDraft['embedTemplates'] {
  return {
    newTickets: toEditableEmbedTemplate('newTickets', templates.newTickets),
    newPunishments: toEditableEmbedTemplate('newPunishments', templates.newPunishments),
    auditLogs: toEditableEmbedTemplate('auditLogs', templates.auditLogs),
  };
}

function toEmbedTemplateConfig({ fields, ...template }: EditableEmbedTemplate): WebhookEmbedTemplateConfig {
  return {
    ...template,
    fields: fields.map(({ name, value, inline }) => ({ name, value, inline })),
  };
}

export function webhookDraftOf(settings: WebhookConfiguration | null): WebhookDraft {
  if (settings === null) {
    return {
      replacementWebhookUrl: null,
      discordAdminRoleId: '',
      botName: DEFAULT_BOT_NAME,
      avatarUrl: '',
      enabled: false,
      notifications: { newTickets: true, newPunishments: true, auditLogs: false },
      embedTemplates: toEditableTemplates(EMPTY_WEBHOOK_EMBED_TEMPLATES),
    };
  }
  return {
    replacementWebhookUrl: settings.replacementWebhookUrl,
    discordAdminRoleId: settings.discordAdminRoleId,
    botName: settings.botName,
    avatarUrl: settings.avatarUrl,
    enabled: settings.enabled,
    notifications: settings.notifications,
    embedTemplates: toEditableTemplates(settings.embedTemplates),
  };
}

export function webhookConfigurationOfDraft(draft: WebhookDraft, stored: WebhookConfiguration | null): WebhookConfiguration {
  return {
    discordWebhookConfigured: stored?.discordWebhookConfigured ?? false,
    discordWebhookUrlSuffix: stored?.discordWebhookUrlSuffix ?? '',
    ...draft,
    embedTemplates: {
      newTickets: toEmbedTemplateConfig(draft.embedTemplates.newTickets),
      newPunishments: toEmbedTemplateConfig(draft.embedTemplates.newPunishments),
      auditLogs: toEmbedTemplateConfig(draft.embedTemplates.auditLogs),
    },
  };
}

export function embedColorHex(color: string): string | null {
  const digits = EMBED_COLOR_PATTERN.exec(color)?.[1];
  return digits === undefined ? null : `#${digits}`;
}

export function embedTemplateProblems(template: EditableEmbedTemplate): EmbedTemplateProblems | null {
  const color = template.color !== '' && embedColorHex(template.color) === null;
  const fields = new Map(template.fields.flatMap((field): [string, EmbedFieldProblems][] => {
    const problems = { name: field.name === '', value: field.value === '' };
    return problems.name || problems.value ? [[field.key, problems]] : [];
  }));
  return color || fields.size > 0 ? { color, fields } : null;
}

export function isEmbedTemplateType(value: string): value is EmbedTemplateType {
  return Object.hasOwn(EMPTY_WEBHOOK_EMBED_TEMPLATES, value);
}

export function isValidRoleId(value: string): boolean {
  return ROLE_ID_PATTERN.test(value);
}

export function isValidWebhookDraft(draft: WebhookDraft): boolean {
  return isValidRoleId(draft.discordAdminRoleId)
    && Object.values(draft.embedTemplates).every((template) => embedTemplateProblems(template) === null);
}
