import type { EmbedTemplateType } from './webhook-draft';

export const WEBHOOK_EVENT_LABEL_KEYS: Readonly<Record<EmbedTemplateType, string>> = {
  newTickets: 'settings.webhook.notifyNewTickets',
  newPunishments: 'settings.webhook.notifyNewPunishments',
  auditLogs: 'settings.webhook.notifyAuditLogs',
};

export const WEBHOOK_EVENTS: readonly EmbedTemplateType[] = ['newTickets', 'newPunishments', 'auditLogs'];
