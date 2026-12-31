import { useMemo } from 'react';
import { queryOptions, useQuery, useMutation, useMutationState, keepPreviousData, type Mutation } from '@tanstack/react-query';
import { z } from '@/lib/zod';
import { create, toJson, type JsonObject } from '@bufbuild/protobuf';
import type { Timestamp } from '@bufbuild/protobuf/wkt';
import { queryClient } from '@/api/query-client';
import { apiErrorCode, parseJsonOrNull } from '@/api/http-error';
import { RECORD_VERIFICATION_REQUIRED } from '@/features/ticket/public/public-record-access';
import { protoFetch, protoFetchOrNull, protoSend } from '@/api/proto-fetch';
import { optionalField } from '@/lib/defined-fields';
import type { MediaKindId } from '@/features/media/media-kind';
import { awaitsUpload, PROCESSING_POLL_MS } from '@/features/media/pending-media';
import { tsToDate, tsToIso, toNum } from '@/api/proto-ui';
import {
  invalidateTargets,
  punishmentInvalidationTargets,
  TICKET_SUMMARY_TARGETS,
  TICKET_TARGETS,
} from '@/api/realtime/realtime-invalidation-targets';
import { ticketAttachmentStructs, type TicketAttachmentInput } from '@/features/ticket/messages/ticket-attachments';
import { DEFAULT_TICKET_LIST_FILTERS, type TicketListFilters } from '@/features/ticket/list/ticket-list-filters';
import {
  isOnlyPendingTicketChange,
  changesTicket,
  TICKET_CHANGE_MUTATION_KEY,
  TICKET_UPDATE_MUTATION_KEY,
  withoutTag,
  pendingReply,
  withPendingUpdate,
  withTag,
} from '@/features/ticket/ticket-pending-update';
import { addReplyRequest, updateTicketRequest, type TicketReplyInput, type TicketUpdateInput } from '@/features/ticket/ticket-wire';
import {
  PaginatedTicketsResponseSchema,
  type PaginatedTicketsResponse,
  type TicketListItemResponse,
  TicketResponseSchema,
  type TicketResponse,
  type TicketReply,
  type TicketNote,
  type TicketChatMessage,
  type AIAnalysisResult,
  type AiEvidenceQuote,
  CreateTicketRequestSchema,
  CreateTicketResponseSchema,
  UpdateTicketRequestSchema,
  AddReplyRequestSchema,
  AddTagRequestSchema,
  AssignableStaffResponseSchema,
  type AssignableStaffResponse_AssignableStaffMember,
  TicketAssigneesSchema,
  TicketTagsResponseSchema,
  AddTicketReplyResponseSchema,
  SubmitTicketFormRequestSchema,
  SubmitPublicTicketResponseSchema,
  BulkTicketUpdateRequestSchema,
  BulkTicketUpdateResponseSchema,
  PublicTicketResponseSchema,
  type PublicTicketResponse,
  type PublicTicketReply,
  PlayerTicketsResponseSchema,
  type PlayerTicketItem,
  type TicketMedia,
  TicketsMediaResponseSchema,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { MediaKind } from '@proto/modl/v1/media_pb.ts';
import { AISuggestionActionResponseSchema, ApplyAIPunishmentRequestSchema } from '@proto/modl/v1/settings_pb.ts';

import { usePermissions } from '@/app/session/use-permissions';
import {
  fetchPublicRecord,
  postPublicRecord,
  requestPublicVerification,
  verifyPublicCode,
} from './public/public-verification';
import {
  ASSIGNABLE_STAFF_PATH,
  ASSIGNABLE_STAFF_QUERY_KEY,
  PANEL_TICKETS_PATH,
  isPanelTicketQueryKey,
  panelTicketQueryKey,
  playerTicketsQueryKey,
  ticketListQueryKey,
  ticketsMediaQueryKey,
} from './ticket-query-keys';
import { mediaStatusOf, type MediaStatusId } from '@/features/media/media-status';
import type { QueryGate } from '@/api/query-gate';

export function publicTicketQueryKey(id: string) {
  return ['/v1/public/tickets', id] as const;
}

const timestampToIso = (t?: Timestamp): string | undefined => {
  const date = tsToDate(t);
  return date ? date.toISOString() : undefined;
};

function mapReply(reply: TicketReply) {
  return { ...reply, created: toNum(reply.created) };
}

function readCreatorEmail(data: JsonObject | undefined): string | undefined {
  const raw = data?.['creatorEmail'] ?? data?.['contactEmail'];
  return typeof raw === 'string' && raw.trim().length > 0 ? raw.trim() : undefined;
}

function accessKeyOfPublicUrl(publicUrl: string): string | null {
  if (!publicUrl) return null;
  try {
    return new URL(publicUrl).searchParams.get('key');
  } catch {
    return null;
  }
}

function mapListItem(item: TicketListItemResponse) {
  return {
    ...item,
    date: toNum(item.date),
    lastReply: item.lastReply ? mapReply(item.lastReply) : undefined,
  };
}

export type TicketListItem = ReturnType<typeof mapListItem>;

function mapPaginatedTickets(response: PaginatedTicketsResponse) {
  return {
    tickets: response.tickets.map(mapListItem),
    counts: { open: toNum(response.open), closed: toNum(response.closed) },
    pagination: response.pagination
      ? { ...response.pagination, totalTickets: toNum(response.pagination.totalTickets) }
      : undefined,
    filters: response.filters,
  };
}

const publicReplyAttachmentSchema = z.object({
  url: z.string(),
  fileName: z.string().optional().catch(undefined),
});

export type PublicTicketReplyAttachment = z.infer<typeof publicReplyAttachmentSchema>;

function mapPublicReplyAttachments(attachments: readonly JsonObject[]): PublicTicketReplyAttachment[] {
  return attachments.flatMap((attachment) => {
    const parsed = publicReplyAttachmentSchema.safeParse(attachment);
    return parsed.success ? [parsed.data] : [];
  });
}

function mapPublicReply(reply: PublicTicketReply) {
  return { ...reply, created: timestampToIso(reply.created), attachments: mapPublicReplyAttachments(reply.attachments) };
}

function mapPublicTicketResponse(ticket: PublicTicketResponse) {
  return {
    ...ticket,
    created: timestampToIso(ticket.created),
    replies: ticket.replies.map(mapPublicReply),
    chatMessages: ticket.chatMessages.map((m) => ({ ...m, timestamp: timestampToIso(m.timestamp) })),
  };
}

export function ticketsQuery(filters: TicketListFilters = {}) {
  const {
    page = DEFAULT_TICKET_LIST_FILTERS.page,
    limit = DEFAULT_TICKET_LIST_FILTERS.limit,
    search = DEFAULT_TICKET_LIST_FILTERS.search,
    status = DEFAULT_TICKET_LIST_FILTERS.status,
    types = DEFAULT_TICKET_LIST_FILTERS.types,
    labels = DEFAULT_TICKET_LIST_FILTERS.labels,
    assignees = DEFAULT_TICKET_LIST_FILTERS.assignees,
    media = DEFAULT_TICKET_LIST_FILTERS.media,
    automod = DEFAULT_TICKET_LIST_FILTERS.automod,
    sort = DEFAULT_TICKET_LIST_FILTERS.sort,
  } = filters;

  return queryOptions({
    queryKey: ticketListQueryKey({ page, limit, search, status, types, labels, assignees, media, automod, sort }),
    queryFn: async () => {
      const params = new URLSearchParams();
      params.append('page', page.toString());
      params.append('limit', limit.toString());
      if (search) params.append('search', search);
      if (status) params.append('status', status);
      if (types.length > 0) {
        types.forEach(type => params.append('type', type));
      }
      if (labels.length > 0) {
        labels.forEach(label => params.append('labels', label));
      }
      if (assignees.length > 0) {
        assignees.forEach(assignee => params.append('assignee', assignee));
      }
      media.forEach(kind => params.append('media', kind));
      if (automod) params.append('automod', 'true');
      if (sort) params.append('sort', sort);

      const response = await protoFetch(PaginatedTicketsResponseSchema, `${PANEL_TICKETS_PATH}?${params.toString()}`);
      return mapPaginatedTickets(response);
    },
    staleTime: 30000,
  });
}

export function useTickets(filters?: TicketListFilters) {
  return useQuery({ ...ticketsQuery(filters), refetchOnWindowFocus: true, placeholderData: keepPreviousData });
}

export function useTicket(id: string, accessReady: boolean) {
  return useQuery({
    queryKey: publicTicketQueryKey(id),
    queryFn: async () => {
      const ticket = await fetchPublicRecord(id, PublicTicketResponseSchema);
      if (ticket === null || 'requiresVerification' in ticket) return ticket;
      return mapPublicTicketResponse(ticket);
    },
    enabled: !!id && accessReady,
    retry: false,
    staleTime: 30000,
    gcTime: 1000 * 60 * 10,
    refetchOnWindowFocus: true
  });
}

export type PublicTicket = ReturnType<typeof mapPublicTicketResponse>;

export interface PublicTicketCreation {
  type: string;
  subject: string;
  creatorName: string;
  creatorEmail: string | null;
  formData: JsonObject;
  fieldLabels: Record<string, string>;
  attachments: readonly JsonObject[];
  emailAuthEnabled: boolean;
}

export function useCreatePublicTicket() {
  return useMutation({
    mutationFn: async (ticket: PublicTicketCreation) => {
      const request = create(CreateTicketRequestSchema, {
        type: ticket.type,
        subject: ticket.subject,
        creatorName: ticket.creatorName,
        creatorEmail: ticket.creatorEmail ?? undefined,
        formData: ticket.formData,
        fieldLabels: ticket.fieldLabels,
        attachments: [...ticket.attachments],
        emailAuthEnabled: ticket.emailAuthEnabled,
      });
      return protoSend('POST', '/v1/public/tickets', CreateTicketRequestSchema, request, CreateTicketResponseSchema);
    },
  });
}

interface SubmitTicketFormInput {
  subject?: string;
  creatorEmail?: string;
  emailAuthEnabled?: boolean;
  formData?: JsonObject;
  attachments?: readonly TicketAttachmentInput[];
  fieldLabels?: Record<string, string>;
}

const optionalText = z.string().nullish().transform((value) => value ?? undefined).catch(undefined);

export interface PlayerTicket {
  readonly id: string;
  readonly subject: string | undefined;
  readonly status: string;
  readonly type: string;
  readonly created: string | null;
  readonly creatorName: string | undefined;
  readonly creatorUuid: string | undefined;
  readonly reportedPlayer: string | undefined;
  readonly reportedPlayerUuid: string | undefined;
  readonly locked: boolean;
  readonly tags: string[];
  readonly assignedTo: string[];
}

function toPlayerTicket(ticket: PlayerTicketItem): PlayerTicket {
  return {
    id: ticket.id,
    subject: ticket.subject,
    status: ticket.status,
    type: ticket.type,
    created: tsToIso(ticket.created),
    creatorName: ticket.creatorName,
    creatorUuid: ticket.creatorUuid,
    reportedPlayer: ticket.reportedPlayer,
    reportedPlayerUuid: ticket.reportedPlayerUuid,
    locked: ticket.locked,
    tags: [...ticket.tags],
    assignedTo: [...ticket.assignedTo],
  };
}

const ticketAttachmentSchema = z.object({
  url: optionalText,
  fileName: optionalText,
  fileType: optionalText,
});

export type TicketAttachment = z.infer<typeof ticketAttachmentSchema>;

export interface PanelTicketReply {
  id: string;
  name: string;
  avatar: string;
  content: string;
  type: string;
  created: number;
  staff: boolean;
  action: string;
  attachments: TicketAttachment[];
  isPending: boolean;
}

export interface PanelTicketNote {
  text: string;
  issuerName: string;
  date: number;
  attachments: TicketAttachment[];
}

export interface PanelTicketChatLine {
  sender: string;
  text: string;
  timestamp: number | null;
}

export interface PanelTicketAiSuggestedAction {
  punishmentTypeId: number;
  severity: string;
}

export type PanelTicketAiQuote =
  | { kind: 'chat'; lineIndex: number; text: string }
  | { kind: 'voice'; clipId: string; speakerUuid: string; lineKey: string };

export interface PanelTicketAiAnalysis {
  analysis: string;
  suggestedAction: PanelTicketAiSuggestedAction | null;
  wasAppliedAutomatically: boolean;
  appliedBy: string | undefined;
  dismissed: boolean;
  createdAt: number;
  quotes: PanelTicketAiQuote[];
  unverified: boolean;
  punishmentId: string | undefined;
}

export interface PanelTicketMedia {
  kind: MediaKindId;
  id: string;
  status: MediaStatusId;
  targetName: string;
  durationMs: number;
  trackCount: number;
  capturedAt: string | null;
}

const MEDIA_KINDS: Readonly<Record<MediaKind, MediaKindId | null>> = {
  [MediaKind.UNSPECIFIED]: null,
  [MediaKind.REPLAY]: 'replay',
  [MediaKind.VOICE]: 'voice',
};

function mapTicketMedia(media: readonly TicketMedia[]): PanelTicketMedia[] {
  return media.flatMap((entry) => {
    const kind = MEDIA_KINDS[entry.kind];
    return kind === null ? [] : [{
      kind,
      id: entry.id,
      status: mediaStatusOf(entry.status),
      targetName: entry.targetName,
      durationMs: entry.durationMs,
      trackCount: entry.trackCount,
      capturedAt: timestampToIso(entry.capturedAt) ?? null,
    }];
  });
}

const TICKETS_MEDIA_PATH = `${PANEL_TICKETS_PATH}/media`;

const TICKETS_MEDIA_BATCH = 50;

async function fetchTicketsMedia(ids: readonly string[]): Promise<PanelTicketMedia[]> {
  const params = new URLSearchParams();
  ids.forEach((id) => { params.append('ids', id); });
  const response = await protoFetch(TicketsMediaResponseSchema, `${TICKETS_MEDIA_PATH}?${params.toString()}`);
  return ids.flatMap((id) => mapTicketMedia(response.byTicket[id]?.media ?? []));
}

export function useTicketsMedia(ticketIds: readonly string[], { enabled = true }: QueryGate = {}) {
  const ids = [...new Set(ticketIds)].sort();
  return useQuery({
    queryKey: ticketsMediaQueryKey(ids),
    queryFn: async (): Promise<PanelTicketMedia[]> => {
      const batches: string[][] = [];
      for (let start = 0; start < ids.length; start += TICKETS_MEDIA_BATCH) {
        batches.push(ids.slice(start, start + TICKETS_MEDIA_BATCH));
      }
      return (await Promise.all(batches.map(fetchTicketsMedia))).flat();
    },
    enabled: enabled && ids.length > 0,
    refetchOnWindowFocus: false,
  });
}

export interface PanelTicket {
  id: string;
  type: string;
  subject: string;
  status: string;
  locked: boolean;
  hidden: boolean;
  creatorName: string;
  creatorUuid: string;
  creatorEmail: string | undefined;
  emailAuthEnabled: boolean;
  reportedBy: string;
  reportedPlayer: string;
  reportedPlayerUuid: string;
  date: number;
  messages: PanelTicketReply[];
  notes: PanelTicketNote[];
  tags: string[];
  assignedTo: string[];
  chatMessages: PanelTicketChatLine[];
  aiAnalysis: PanelTicketAiAnalysis | null;
  replayUrl: string;
  media: PanelTicketMedia[];
  publicUrl: string;
  publicAccessKey: string | null;
  appealPunishmentId: string | undefined;
  appealPlayerUuid: string | undefined;
  automod: boolean;
  automated: boolean;
}

const legacyChatLineSchema = z.object({
  username: optionalText,
  sender: optionalText,
  message: optionalText,
  content: optionalText,
  timestamp: z.union([z.string(), z.number()]).nullish().catch(undefined),
});

function finiteMillisOrNull(value: string | number | null | undefined): number | null {
  if (value === null || value === undefined) return null;
  const millis = typeof value === 'string' ? Date.parse(value) : value;
  return Number.isFinite(millis) && millis > 0 ? millis : null;
}

function parseAttachments(attachments: readonly unknown[]): TicketAttachment[] {
  return attachments.flatMap((attachment) => {
    const parsed = ticketAttachmentSchema.safeParse(attachment);
    return parsed.success ? [parsed.data] : [];
  });
}

function nonBlankText(data: JsonObject | undefined, key: string): string | undefined {
  const value = data?.[key];
  return typeof value === 'string' && value.trim().length > 0 ? value : undefined;
}

function mapPanelReply(reply: TicketReply): PanelTicketReply {
  return {
    id: reply.id,
    name: reply.name,
    avatar: reply.avatar,
    content: reply.content,
    type: reply.type,
    created: toNum(reply.created),
    staff: reply.staff,
    action: reply.action,
    attachments: parseAttachments(reply.attachments),
    isPending: false,
  };
}

function mapPanelNote(note: TicketNote): PanelTicketNote {
  return {
    text: note.text,
    issuerName: note.issuerName,
    date: toNum(note.date),
    attachments: parseAttachments(note.attachments),
  };
}

function mapChatLine(message: TicketChatMessage): PanelTicketChatLine {
  const timestamp = finiteMillisOrNull(toNum(message.timestamp));
  if (message.sender || !message.content) {
    return { sender: message.sender, text: message.content, timestamp };
  }
  const legacy = legacyChatLineSchema.safeParse(parseJsonOrNull(message.content));
  if (!legacy.success) {
    return { sender: '', text: message.content, timestamp };
  }
  return {
    sender: legacy.data.username ?? legacy.data.sender ?? '',
    text: legacy.data.message ?? legacy.data.content ?? message.content,
    timestamp: finiteMillisOrNull(legacy.data.timestamp) ?? timestamp,
  };
}

function mapAiAnalysis(analysis: AIAnalysisResult | undefined): PanelTicketAiAnalysis | null {
  if (!analysis) return null;
  return {
    analysis: analysis.analysis,
    suggestedAction: analysis.suggestedAction
      ? { punishmentTypeId: analysis.suggestedAction.punishmentTypeId, severity: analysis.suggestedAction.severity }
      : null,
    wasAppliedAutomatically: analysis.wasAppliedAutomatically,
    appliedBy: analysis.appliedBy,
    dismissed: analysis.dismissed,
    createdAt: toNum(analysis.createdAt),
    quotes: analysis.quotes.flatMap(mapAiQuote),
    unverified: analysis.unverified,
    punishmentId: analysis.punishmentId,
  };
}

function mapAiQuote(quote: AiEvidenceQuote): PanelTicketAiQuote[] {
  switch (quote.source.case) {
    case 'chat':
      return [{ kind: 'chat', lineIndex: quote.source.value.lineIndex, text: quote.source.value.text }];
    case 'voice':
      return [{
        kind: 'voice',
        clipId: quote.source.value.clipId,
        speakerUuid: quote.source.value.speakerUuid,
        lineKey: quote.source.value.lineKey,
      }];
    case undefined:
      return [];
  }
}

function mapPanelTicket(ticket: TicketResponse): PanelTicket {
  return {
    id: ticket.id,
    type: ticket.type,
    subject: ticket.subject,
    status: ticket.status,
    locked: ticket.locked,
    hidden: ticket.hidden,
    creatorName: ticket.creatorName,
    creatorUuid: ticket.creatorUuid,
    creatorEmail: readCreatorEmail(ticket.data),
    emailAuthEnabled: ticket.emailAuthEnabled,
    reportedBy: ticket.reportedBy,
    reportedPlayer: ticket.reportedPlayer,
    reportedPlayerUuid: ticket.reportedPlayerUuid,
    date: toNum(ticket.date),
    messages: ticket.messages.map(mapPanelReply),
    notes: ticket.notes.map(mapPanelNote),
    tags: ticket.tags,
    assignedTo: ticket.assignedTo,
    chatMessages: ticket.chatMessages.map(mapChatLine),
    aiAnalysis: mapAiAnalysis(ticket.aiAnalysis),
    replayUrl: ticket.replayUrl,
    media: mapTicketMedia(ticket.media),
    publicUrl: ticket.publicUrl,
    publicAccessKey: accessKeyOfPublicUrl(ticket.publicUrl),
    appealPunishmentId: nonBlankText(ticket.data, 'punishmentId'),
    appealPlayerUuid: nonBlankText(ticket.data, 'playerUuid'),
    automod: ticket.automod,
    automated: ticket.automated,
  };
}

function panelTicketPath(id: string): string {
  return `${PANEL_TICKETS_PATH}/${encodeURIComponent(id)}`;
}

function panelTicketQuery(id: string) {
  return queryOptions({
    queryKey: panelTicketQueryKey(id),
    queryFn: async (): Promise<PanelTicket | null> => {
      const response = await protoFetchOrNull(TicketResponseSchema, panelTicketPath(id));
      return response ? mapPanelTicket(response) : null;
    },
    staleTime: 30000,
    gcTime: 1000 * 60 * 10,
  });
}

function cachedTicketQueryKey(id: string) {
  return panelTicketQuery(id).queryKey;
}

function changeCachedTicket(id: string, change: (ticket: PanelTicket) => PanelTicket) {
  queryClient.setQueryData(cachedTicketQueryKey(id), (ticket) => (ticket ? change(ticket) : ticket));
}

async function stopLoadingTicket(id: string) {
  await queryClient.cancelQueries({ queryKey: cachedTicketQueryKey(id), exact: true });
}

async function refreshTicket(id: string) {
  await queryClient.invalidateQueries({ queryKey: cachedTicketQueryKey(id), exact: true });
}

function refreshTicketsExcept(id: string) {
  void queryClient.invalidateQueries({
    queryKey: [PANEL_TICKETS_PATH],
    predicate: (query) => !isPanelTicketQueryKey(query.queryKey, id),
  });
  void invalidateTargets(queryClient, TICKET_SUMMARY_TARGETS);
}

function isLoadingTicket(id: string): boolean {
  return queryClient.isFetching({ queryKey: cachedTicketQueryKey(id), exact: true }) > 0;
}

function settleTicketChange(id: string, change: (ticket: PanelTicket) => PanelTicket) {
  if (isOnlyPendingTicketChange(queryClient, id) && !isLoadingTicket(id)) {
    changeCachedTicket(id, change);
  } else {
    void refreshTicket(id);
  }
  refreshTicketsExcept(id);
}

interface UpdateTicketVariables {
  id: string;
  data: TicketUpdateInput;
  author?: string;
  uploadReplyFiles?: () => Promise<TicketAttachmentInput[]>;
}

const REPLY_TIMEOUT_MS = 3_000;

async function sendTicketUpdate({ id, data, uploadReplyFiles }: UpdateTicketVariables): Promise<PanelTicket> {
  const sent = data.newReply === undefined || uploadReplyFiles === undefined
    ? data
    : { ...data, newReply: { ...data.newReply, attachments: await uploadReplyFiles() } };
  return mapPanelTicket(await protoSend(
    'PATCH',
    panelTicketPath(id),
    UpdateTicketRequestSchema,
    updateTicketRequest(sent),
    TicketResponseSchema,
    sent.newReply === undefined ? {} : { signal: AbortSignal.timeout(REPLY_TIMEOUT_MS) },
  ));
}

export function useUpdateTicket() {
  return useMutation({
    mutationKey: TICKET_UPDATE_MUTATION_KEY,
    networkMode: 'always',
    mutationFn: sendTicketUpdate,
    onMutate: async ({ id, data, author }) => {
      await stopLoadingTicket(id);
      const previous = queryClient.getQueryData(cachedTicketQueryKey(id));
      changeCachedTicket(id, (ticket) => withPendingUpdate(ticket, data, author ?? '', Date.now()));
      return { previous };
    },
    onError: (_error, { id }, context) => {
      const previous = context?.previous;
      if (previous && isOnlyPendingTicketChange(queryClient, id)) {
        changeCachedTicket(id, () => previous);
      }
      void refreshTicket(id);
    },
    onSuccess: (ticket, { id }) => {
      changeCachedTicket(id, (shown) => ({ ...shown, messages: ticket.messages }));
      settleTicketChange(id, () => ticket);
    },
  });
}

function usePendingUpdates<Result>(id: string, select: (update: UpdateTicketVariables, submittedAt: number) => Result): (Result | undefined)[] {
  return useMutationState<Result | undefined, Mutation<PanelTicket, Error, UpdateTicketVariables>>({
    filters: {
      mutationKey: TICKET_UPDATE_MUTATION_KEY,
      status: 'pending',
      predicate: (mutation) => changesTicket(mutation.state.variables, id),
    },
    select: ({ state: { variables, submittedAt } }) => variables && select(variables, submittedAt),
  });
}

export function useOutgoingReplies(id: string): PanelTicketReply[] {
  const pending = usePendingUpdates(id, ({ data, author }, submittedAt) => data.newReply && pendingReply(data.newReply, author ?? '', submittedAt));
  return useMemo(() => pending.filter((reply) => reply !== undefined), [pending]);
}

export function useIsAddingNote(id: string): boolean {
  return usePendingUpdates(id, ({ data }) => data.newNote !== undefined).includes(true);
}

type AssignableStaffMember = Pick<AssignableStaffResponse_AssignableStaffMember, 'name' | 'minecraftUuid'>;

const NO_STAFF: readonly AssignableStaffMember[] = [];

interface TicketTagChange {
  id: string;
  tag: string;
}

type ChangeTag = (ticket: PanelTicket, tag: string) => PanelTicket;

function useTicketTagChange(send: (change: TicketTagChange) => Promise<string[]>, apply: ChangeTag, undo: ChangeTag) {
  return useMutation({
    mutationKey: TICKET_CHANGE_MUTATION_KEY,
    mutationFn: send,
    onMutate: async ({ id, tag }) => {
      await stopLoadingTicket(id);
      changeCachedTicket(id, (ticket) => apply(ticket, tag));
    },
    onError: (_error, { id, tag }) => {
      changeCachedTicket(id, (ticket) => undo(ticket, tag));
      void refreshTicket(id);
    },
    onSuccess: (tags, { id }) => {
      settleTicketChange(id, (ticket) => ({ ...ticket, tags }));
    },
  });
}

async function sendAddedTag({ id, tag }: TicketTagChange): Promise<string[]> {
  const response = await protoSend(
    'POST',
    `${panelTicketPath(id)}/tags`,
    AddTagRequestSchema,
    create(AddTagRequestSchema, { tag }),
    TicketTagsResponseSchema,
  );
  return response.tags;
}

async function sendRemovedTag({ id, tag }: TicketTagChange): Promise<string[]> {
  const response = await protoFetch(
    TicketTagsResponseSchema,
    `${panelTicketPath(id)}/tags/${encodeURIComponent(tag)}`,
    { method: 'DELETE' },
  );
  return response.tags;
}

export function useAddTicketTag() {
  return useTicketTagChange(sendAddedTag, withTag, withoutTag);
}

export function useRemoveTicketTag() {
  return useTicketTagChange(sendRemovedTag, withoutTag, withTag);
}

export function useAssignableStaff(): readonly AssignableStaffMember[] {
  const { canAssignTickets } = usePermissions();
  const { data } = useQuery({
    queryKey: ASSIGNABLE_STAFF_QUERY_KEY,
    queryFn: async () => (await protoFetch(AssignableStaffResponseSchema, ASSIGNABLE_STAFF_PATH)).staff,
    enabled: canAssignTickets,
  });
  return data ?? NO_STAFF;
}

function useSelfAssignment(method: 'PUT' | 'DELETE') {
  return useMutation({
    mutationKey: TICKET_CHANGE_MUTATION_KEY,
    mutationFn: async ({ id }: { id: string }) => {
      const response = await protoFetch(TicketAssigneesSchema, `${panelTicketPath(id)}/assignees/self`, { method });
      return response.names;
    },
    onSuccess: (assignedTo, { id }) => {
      settleTicketChange(id, (ticket) => ({ ...ticket, assignedTo }));
    },
  });
}

export function useAssignTicketToSelf() {
  return useSelfAssignment('PUT');
}

export function useUnassignTicketFromSelf() {
  return useSelfAssignment('DELETE');
}

const TICKET_ALREADY_SUBMITTED = 'TICKET_ALREADY_SUBMITTED';

function refreshWhenAccessExpired(error: Error, { id }: { id: string }) {
  if (apiErrorCode(error) === RECORD_VERIFICATION_REQUIRED) {
    void queryClient.invalidateQueries({ queryKey: publicTicketQueryKey(id) });
  }
}

function refreshWhenSubmitRefused(error: Error, variables: { id: string }) {
  if (apiErrorCode(error) === TICKET_ALREADY_SUBMITTED) {
    void queryClient.invalidateQueries({ queryKey: publicTicketQueryKey(variables.id) });
    return;
  }
  refreshWhenAccessExpired(error, variables);
}

export function useAddTicketReply() {
  return useMutation({
    mutationFn: async ({ id, reply }: { id: string, reply: TicketReplyInput }) => {
      const request = addReplyRequest(reply);

      return postPublicRecord(
        id,
        '/replies',
        toJson(AddReplyRequestSchema, request),
        AddTicketReplyResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      void queryClient.invalidateQueries({ queryKey: publicTicketQueryKey(variables.id) });
    },
    onError: refreshWhenAccessExpired,
  });
}

export function useSubmitTicketForm() {
  return useMutation({
    mutationFn: async ({ id, formData }: { id: string, formData: SubmitTicketFormInput }) => {
      const { attachments, ...fields } = formData;
      const request = create(SubmitTicketFormRequestSchema, {
        ...fields,
        attachments: ticketAttachmentStructs(attachments),
      });

      return postPublicRecord(
        id,
        '/submit',
        toJson(SubmitTicketFormRequestSchema, request),
        SubmitPublicTicketResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      void queryClient.invalidateQueries({ queryKey: publicTicketQueryKey(variables.id) });
    },
    onError: refreshWhenSubmitRefused,
  });
}

export function useRequestTicketVerification() {
  return useMutation({
    mutationFn: async (ticketId: string) => requestPublicVerification(ticketId)
  });
}

export function useVerifyTicketCode() {
  return useMutation({
    mutationFn: async ({ ticketId, code }: { ticketId: string, code: string }) =>
      verifyPublicCode(ticketId, code),
    onSuccess: async (_data, { ticketId }) => queryClient.invalidateQueries({ queryKey: publicTicketQueryKey(ticketId) }),
  });
}

function awaitsMediaUpload(ticket: PanelTicket | null | undefined, now: number): boolean {
  return ticket?.media.some(({ status, capturedAt }) => awaitsUpload({
    status,
    capturedAt: capturedAt === null ? null : Date.parse(capturedAt),
  }, now)) ?? false;
}

export function usePanelTicket(id: string) {
  return useQuery({
    ...panelTicketQuery(id),
    enabled: !!id,
    refetchOnWindowFocus: true,
    refetchInterval: (query) => (awaitsMediaUpload(query.state.data, Date.now()) ? PROCESSING_POLL_MS : false),
  });
}

export function usePlayerAllTickets(uuid: string, { enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: playerTicketsQueryKey(uuid),
    queryFn: async (): Promise<PlayerTicket[]> => {
      const response = await protoFetchOrNull(PlayerTicketsResponseSchema, `${PANEL_TICKETS_PATH}/player/${encodeURIComponent(uuid)}`);
      return response === null ? [] : response.tickets.map(toPlayerTicket);
    },
    enabled: enabled && uuid !== '',
    staleTime: 30000,
    refetchOnWindowFocus: true
  });
}

interface BulkTicketUpdate {
  ticketIds: string[];
  locked?: boolean;
  addLabels?: string[];
  removeLabels?: string[];
  assignees?: string[];
}

export function useBulkUpdateTickets() {
  return useMutation({
    mutationFn: async ({ assignees, ...update }: BulkTicketUpdate) =>
      protoSend(
        'POST',
        `${PANEL_TICKETS_PATH}/bulk`,
        BulkTicketUpdateRequestSchema,
        create(BulkTicketUpdateRequestSchema, {
          ...update,
          ...optionalField('assignees', assignees && create(TicketAssigneesSchema, { names: assignees })),
        }),
        BulkTicketUpdateResponseSchema,
      ),
    onSuccess: () => {
      void invalidateTargets(queryClient, TICKET_TARGETS);
    },
  });
}

export function useApplyTicketAiSuggestion() {
  return useMutation({
    mutationFn: async ({ ticketId }: { ticketId: string, reportedPlayerUuid: string }) =>
      protoSend(
        'POST',
        `${panelTicketPath(ticketId)}/ai-suggestion/apply`,
        ApplyAIPunishmentRequestSchema,
        create(ApplyAIPunishmentRequestSchema, {}),
        AISuggestionActionResponseSchema,
      ),
    onSuccess: async (_data, { ticketId, reportedPlayerUuid }) => {
      refreshTicketsExcept(ticketId);
      if (reportedPlayerUuid !== '') {
        void invalidateTargets(queryClient, punishmentInvalidationTargets(undefined, reportedPlayerUuid));
      }
      await refreshTicket(ticketId);
    },
  });
}

export function useDismissTicketAiSuggestion() {
  return useMutation({
    mutationFn: async ({ ticketId }: { ticketId: string, reportedPlayerUuid: string, punishmentId: string | undefined }) =>
      protoFetch(
        AISuggestionActionResponseSchema,
        `${panelTicketPath(ticketId)}/ai-suggestion/dismiss`,
        { method: 'POST' },
      ),
    onSuccess: async (_data, { ticketId, reportedPlayerUuid, punishmentId }) => {
      if (punishmentId !== undefined) {
        void invalidateTargets(queryClient, punishmentInvalidationTargets(punishmentId, reportedPlayerUuid));
      }
      await refreshTicket(ticketId);
    },
  });
}
