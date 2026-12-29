import { queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  UpdateWebhookSettingsRequestSchema,
  WebhookSettingsSchema,
  WebhookTestResponseSchema,
  type WebhookEmbedTemplate,
  type WebhookSettings,
} from '@proto/modl/v1/settings_pb.ts';
import { optionalField } from '@/lib/defined-fields';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';
import { webhookDeliveryFailureOf, type WebhookDeliveryFailureInfo } from '@/features/settings/general/webhooks/webhook-delivery';
import type { QueryGate } from '@/api/query-gate';
import { nullWithoutAccess } from '../../save/settings-envelope';
import { SETTINGS_STALE_MS, useVersionedSettingsSave, type SettingsWrite, type VersionedSettings } from '../../save/versioned-settings';

const WEBHOOK_SETTINGS_PATH = '/v1/panel/settings/webhooks';

export interface WebhookEmbedFieldConfig {
  name: string;
  value: string;
  inline: boolean;
}

export interface WebhookEmbedTemplateConfig {
  title: string;
  description: string;
  color: string;
  fields: WebhookEmbedFieldConfig[];
}

export interface WebhookNotificationConfig {
  newTickets: boolean;
  newPunishments: boolean;
  auditLogs: boolean;
}

export interface WebhookEmbedTemplatesConfig {
  newTickets: WebhookEmbedTemplateConfig;
  newPunishments: WebhookEmbedTemplateConfig;
  auditLogs: WebhookEmbedTemplateConfig;
}

export interface WebhookConfiguration {
  discordWebhookConfigured: boolean;
  discordWebhookUrlSuffix: string;
  replacementWebhookUrl: string | null;
  discordAdminRoleId: string;
  botName: string;
  avatarUrl: string;
  enabled: boolean;
  notifications: WebhookNotificationConfig;
  embedTemplates: WebhookEmbedTemplatesConfig;
  lastDeliveryFailure?: WebhookDeliveryFailureInfo;
}

const EMPTY_WEBHOOK_EMBED_TEMPLATE: WebhookEmbedTemplateConfig = { title: '', description: '', color: '#000000', fields: [] };

export const EMPTY_WEBHOOK_EMBED_TEMPLATES: WebhookEmbedTemplatesConfig = {
  newTickets: EMPTY_WEBHOOK_EMBED_TEMPLATE,
  newPunishments: EMPTY_WEBHOOK_EMBED_TEMPLATE,
  auditLogs: EMPTY_WEBHOOK_EMBED_TEMPLATE,
};

function toWebhookEmbedTemplateConfig(template: WebhookEmbedTemplate | undefined): WebhookEmbedTemplateConfig {
  if (template === undefined) return EMPTY_WEBHOOK_EMBED_TEMPLATE;
  return {
    title: template.title,
    description: template.description,
    color: template.color,
    fields: template.fields.map((field) => ({ name: field.name, value: field.value, inline: field.inline })),
  };
}

function toWebhookEmbedTemplatesConfig(settings: WebhookSettings): WebhookEmbedTemplatesConfig {
  const templates = settings.embedTemplates;
  return {
    newTickets: toWebhookEmbedTemplateConfig(templates?.newTickets),
    newPunishments: toWebhookEmbedTemplateConfig(templates?.newPunishments),
    auditLogs: toWebhookEmbedTemplateConfig(templates?.auditLogs),
  };
}

function toWebhookConfiguration(settings: WebhookSettings): WebhookConfiguration {
  return {
    discordWebhookConfigured: settings.discordWebhookConfigured,
    discordWebhookUrlSuffix: settings.discordWebhookUrlSuffix,
    replacementWebhookUrl: null,
    discordAdminRoleId: settings.discordAdminRoleId,
    botName: settings.botName,
    avatarUrl: settings.avatarUrl,
    enabled: settings.enabled,
    notifications: {
      newTickets: settings.notifications?.newTickets ?? false,
      newPunishments: settings.notifications?.newPunishments ?? false,
      auditLogs: settings.notifications?.auditLogs ?? false,
    },
    embedTemplates: toWebhookEmbedTemplatesConfig(settings),
    ...optionalField('lastDeliveryFailure', webhookDeliveryFailureOf(settings.lastDeliveryFailure)),
  };
}

function toVersionedWebhookConfiguration(settings: WebhookSettings): VersionedSettings<WebhookConfiguration> {
  return { value: toWebhookConfiguration(settings), version: toNum(settings.version) };
}

const webhookSettingsQuery = queryOptions({
  queryKey: [WEBHOOK_SETTINGS_PATH],
  queryFn: async () => nullWithoutAccess(async () =>
    toVersionedWebhookConfiguration(await protoFetch(WebhookSettingsSchema, WEBHOOK_SETTINGS_PATH))),
  staleTime: SETTINGS_STALE_MS,
  refetchOnWindowFocus: false,
});

export function useWebhookSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...webhookSettingsQuery, enabled });
}

function toUpdateWebhookSettingsRequest(value: WebhookConfiguration, expectedVersion: number) {
  return create(UpdateWebhookSettingsRequestSchema, {
    ...optionalField('discordWebhookUrl', value.replacementWebhookUrl ?? undefined),
    discordAdminRoleId: value.discordAdminRoleId,
    botName: value.botName,
    avatarUrl: value.avatarUrl,
    enabled: value.enabled,
    notifications: value.notifications,
    embedTemplates: value.embedTemplates,
    expectedVersion: BigInt(expectedVersion),
  });
}

export function useSaveWebhookSettings() {
  return useVersionedSettingsSave(webhookSettingsQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<WebhookConfiguration>) =>
    toVersionedWebhookConfiguration(await protoSend(
      'PATCH',
      WEBHOOK_SETTINGS_PATH,
      UpdateWebhookSettingsRequestSchema,
      toUpdateWebhookSettingsRequest(value, expectedVersion),
      WebhookSettingsSchema,
    )));
}

export function useTestWebhook() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      await protoFetch(WebhookTestResponseSchema, `${WEBHOOK_SETTINGS_PATH}/test`, { method: 'POST' });
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: webhookSettingsQuery.queryKey });
    },
  });
}
