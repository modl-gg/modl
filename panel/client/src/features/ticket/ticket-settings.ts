import { queryOptions, useQuery } from '@tanstack/react-query';
import { create, type MessageInitShape } from '@bufbuild/protobuf';
import type { GenMessage } from '@bufbuild/protobuf/codegenv2';
import {
  OffenderThresholdSettingsEnvelopeSchema,
  PatchQuickResponsesRequestSchema,
  PatchStatusThresholdSettingsRequestSchema,
  PatchTicketFormSettingsRequestSchema,
  PatchTicketLabelSettingsRequestSchema,
  QuickResponseSettingsEnvelopeSchema,
  TicketFormSettingsEnvelopeSchema,
  TicketLabelSettingsEnvelopeSchema,
  type CategoryThresholds,
  type OffenderThresholdSettings,
  type QuickResponseSettings,
  type TicketFormSchema,
  type TicketFormSettingsSchema,
  type TicketLabelSettings,
} from '@proto/modl/v1/settings_pb.ts';
import type { TicketFormSettings } from '@/features/form/forms';
import type { QuickResponseAction, QuickResponseCategory, QuickResponsesConfiguration } from '@/features/ticket/quick-responses';
import { definedFields, optionalField } from '@/lib/defined-fields';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import type { QueryGate } from '@/api/query-gate';
import { nullWithoutAccess, toSettingsEnvelope, type SettingsEnvelopeMessage } from '@/features/settings/save/settings-envelope';
import { toTicketFormsDocument, type TicketFormsDocument } from './ticket-forms';
import { PANEL_TICKETS_QUERY_ROOT } from './ticket-query-keys';
import {
  SETTINGS_STALE_MS,
  useVersionedSettingsSave,
  type SettingsWrite,
} from '@/features/settings/save/versioned-settings';

const TICKET_FORMS_PATH = '/v1/panel/settings/ticket-forms';
const QUICK_RESPONSES_PATH = '/v1/panel/settings/quick-responses';
const STATUS_THRESHOLDS_PATH = '/v1/panel/settings/status-thresholds';
const TICKET_LABELS_PATH = '/v1/panel/settings/ticket-labels';

function toTicketFormInit(form: TicketFormSettings): MessageInitShape<typeof TicketFormSchema> {
  return { ...form, fields: form.fields.map(definedFields), sections: form.sections.map(definedFields) };
}

function toTicketFormsInit(document: TicketFormsDocument): MessageInitShape<typeof TicketFormSettingsSchema> {
  return {
    bug: toTicketFormInit(document.bug),
    support: toTicketFormInit(document.support),
    application: toTicketFormInit(document.application),
    player: document.player && toTicketFormInit(document.player),
    chat: document.chat && toTicketFormInit(document.chat),
  };
}

type QuickResponseCategoryMessage = QuickResponseSettings['categories'][number];
type QuickResponseActionMessage = QuickResponseCategoryMessage['actions'][number];

const APPEAL_ACTIONS = ['pardon', 'reduce', 'reject', 'none'] as const satisfies readonly NonNullable<QuickResponseAction['appealAction']>[];

function toQuickResponseAction(action: QuickResponseActionMessage, index: number): QuickResponseAction {
  return {
    id: action.id,
    name: action.name,
    message: action.message,
    order: action.order ?? index,
    ...optionalField('closeTicket', action.closeTicket),
    ...optionalField('showPunishment', action.showPunishment),
    ...optionalField('appealAction', APPEAL_ACTIONS.find((candidate) => candidate === action.appealAction)),
  };
}

function toQuickResponseCategory(category: QuickResponseCategoryMessage, index: number): QuickResponseCategory {
  return {
    id: category.id,
    name: category.name,
    ticketTypes: [...category.ticketTypes],
    actions: category.actions.map(toQuickResponseAction),
    order: category.order ?? index,
  };
}

function toQuickResponsesConfiguration(settings: QuickResponseSettings | null): QuickResponsesConfiguration {
  return { categories: settings?.categories.map(toQuickResponseCategory) ?? [] };
}

export interface CategoryStatusThresholds {
  medium: number;
  habitual: number;
  pointExpiryMonths: number;
}

export interface StatusThresholds {
  gameplay: CategoryStatusThresholds;
  social: CategoryStatusThresholds;
}

export const DEFAULT_STATUS_THRESHOLDS: StatusThresholds = {
  gameplay: { medium: 5, habitual: 10, pointExpiryMonths: 24 },
  social: { medium: 4, habitual: 8, pointExpiryMonths: 24 },
};

function toCategoryStatusThresholds(thresholds: CategoryThresholds): CategoryStatusThresholds {
  return { medium: thresholds.medium, habitual: thresholds.habitual, pointExpiryMonths: thresholds.pointExpiryMonths };
}

function toStatusThresholds(settings: OffenderThresholdSettings | null): StatusThresholds {
  if (settings?.gameplay === undefined || settings.social === undefined) return DEFAULT_STATUS_THRESHOLDS;
  return { gameplay: toCategoryStatusThresholds(settings.gameplay), social: toCategoryStatusThresholds(settings.social) };
}

export interface TicketLabel {
  id: string;
  name: string;
  color: string;
  description?: string;
}

function toTicketLabels(settings: TicketLabelSettings | null): TicketLabel[] {
  return settings?.labels.map((label) => ({ id: label.id, name: label.name, color: label.color, description: label.description })) ?? [];
}

function toSection<Envelope extends SettingsEnvelopeMessage, Value>(
  decoded: Envelope,
  toValue: (data: NonNullable<Envelope['data']> | null) => Value,
) {
  const envelope = toSettingsEnvelope(decoded);
  return { ...envelope, saved: { value: toValue(envelope.data), version: envelope._meta.version } };
}

function sectionQuery<Envelope extends SettingsEnvelopeMessage, Value>(
  path: string,
  schema: GenMessage<Envelope>,
  toValue: (data: NonNullable<Envelope['data']> | null) => Value,
) {
  const load = async () => nullWithoutAccess(async () => {
    const decoded: Envelope = await protoFetch(schema, path);
    return toSection(decoded, toValue);
  });
  return queryOptions({
    queryKey: [path],
    queryFn: load,
    staleTime: SETTINGS_STALE_MS,
    refetchOnWindowFocus: false,
  });
}

const ticketFormsQuery = sectionQuery(TICKET_FORMS_PATH, TicketFormSettingsEnvelopeSchema, toTicketFormsDocument);
const quickResponsesQuery = sectionQuery(QUICK_RESPONSES_PATH, QuickResponseSettingsEnvelopeSchema, toQuickResponsesConfiguration);
const statusThresholdsQuery = sectionQuery(STATUS_THRESHOLDS_PATH, OffenderThresholdSettingsEnvelopeSchema, toStatusThresholds);
const ticketLabelsQuery = sectionQuery(TICKET_LABELS_PATH, TicketLabelSettingsEnvelopeSchema, toTicketLabels);

export function useTicketFormSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...ticketFormsQuery, enabled });
}

export function useQuickResponses({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...quickResponsesQuery, enabled });
}

export function useTicketFormsDocument({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...ticketFormsQuery, enabled, select: (section) => section?.saved ?? null });
}

export function useQuickResponsesConfiguration({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...quickResponsesQuery, enabled, select: (section) => section?.saved ?? null });
}

export function useStatusThresholdSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...statusThresholdsQuery, enabled, select: (section) => section?.saved ?? null });
}

export function useTicketLabels({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...ticketLabelsQuery, enabled, select: (section) => section?.saved ?? null });
}

export function usePatchTicketForms() {
  return useVersionedSettingsSave(ticketFormsQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<TicketFormsDocument>) => toSection(await protoSend(
    'PATCH',
    TICKET_FORMS_PATH,
    PatchTicketFormSettingsRequestSchema,
    create(PatchTicketFormSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), settings: toTicketFormsInit(value) }),
    TicketFormSettingsEnvelopeSchema,
  ), toTicketFormsDocument));
}

export function usePatchQuickResponses() {
  return useVersionedSettingsSave(quickResponsesQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<QuickResponsesConfiguration>) => toSection(await protoSend(
    'PATCH',
    QUICK_RESPONSES_PATH,
    PatchQuickResponsesRequestSchema,
    create(PatchQuickResponsesRequestSchema, { expectedVersion: BigInt(expectedVersion), categories: value.categories }),
    QuickResponseSettingsEnvelopeSchema,
  ), toQuickResponsesConfiguration));
}

export function usePatchStatusThresholds() {
  return useVersionedSettingsSave(statusThresholdsQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<StatusThresholds>) => toSection(await protoSend(
    'PATCH',
    STATUS_THRESHOLDS_PATH,
    PatchStatusThresholdSettingsRequestSchema,
    create(PatchStatusThresholdSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), settings: value }),
    OffenderThresholdSettingsEnvelopeSchema,
  ), toStatusThresholds));
}

export function usePatchTicketLabels() {
  return useVersionedSettingsSave(ticketLabelsQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<TicketLabel[]>) => toSection(await protoSend(
    'PATCH',
    TICKET_LABELS_PATH,
    PatchTicketLabelSettingsRequestSchema,
    create(PatchTicketLabelSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), labels: value }),
    TicketLabelSettingsEnvelopeSchema,
  ), toTicketLabels), [PANEL_TICKETS_QUERY_ROOT]);
}
