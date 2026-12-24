import { queryOptions, useQuery, useMutation, keepPreviousData } from '@tanstack/react-query';
import { z } from '@/lib/zod';
import { create, toJson, type JsonObject, type MessageInitShape } from '@bufbuild/protobuf';
import type { Timestamp } from '@bufbuild/protobuf/wkt';
import { queryClient } from '../../lib/queryClient';
import { apiErrorCode, parseJsonOrNull } from '@/lib/http-error';
import { ProtoHttpError, protoFetch, protoFetchOrNull, protoSend } from '@/lib/proto-fetch';
import { optionalField } from '@/lib/defined-fields';
import { tsToDate, tsToIso, toNum } from '@/lib/proto-ui';
import { ticketAttachmentStructs, type TicketAttachmentInput } from '@/lib/ticket-attachments';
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
  TicketCountsResponseSchema,
  CreateTicketRequestSchema,
  CreateTicketResponseSchema,
  UpdateTicketRequestSchema,
  AddReplyRequestSchema,
  type AddReplyRequest,
  AddNoteRequestSchema,
  AddTagRequestSchema,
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

import {
  fetchPublicRecord,
  postPublicRecord,
  requestPublicVerification,
  verifyPublicCode,
} from './public-verification';
import {
  PANEL_TICKETS_PATH,
  PANEL_TICKETS_QUERY_ROOT,
  TICKET_COUNTS_PATH,
  TICKET_COUNTS_QUERY_ROOT,
  panelTicketQueryKey,
  playerTicketsQueryKey,
  ticketCountsQueryKey,
  ticketListQueryKey,
} from './ticket-query-keys';
import type { MediaKindId } from './media-shares';
import { mediaStatusOf, type MediaStatusId } from './media-status';
import { playerQueryKey } from './player-query-keys';
import { invalidatePunishmentQueries } from './punishment-invalidation';
import type { QueryGate } from './query-gate';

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
    _id: ticket.id,
    created: timestampToIso(ticket.created),
    date: timestampToIso(ticket.date),
    replies: ticket.replies.map(mapPublicReply),
    messages: ticket.messages.map(mapPublicReply),
    chatMessages: ticket.chatMessages.map((m) => ({ ...m, timestamp: timestampToIso(m.timestamp) })),
  };
}

export interface TicketListFilters {
  page?: number;
  limit?: number;
  search?: string;
  status?: string;
  types?: readonly string[];
  labels?: readonly string[];
  assignees?: readonly string[];
  media?: readonly MediaKindId[];
  automod?: boolean;
  sort?: string;
}

export const DEFAULT_TICKET_LIST_FILTERS = {
  page: 1,
  limit: 25,
  search: '',
  status: 'open',
  types: [],
  labels: [],
  assignees: [],
  media: [],
  automod: false,
  sort: 'newest',
} as const satisfies Required<TicketListFilters>;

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
      const ticket = await fetchPublicRecord('tickets', id, PublicTicketResponseSchema);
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

export function useCreateTicket() {
  return useMutation({
    mutationFn: async (ticketData: MessageInitShape<typeof CreateTicketRequestSchema>) =>
      protoSend(
        'POST',
        PANEL_TICKETS_PATH,
        CreateTicketRequestSchema,
        create(CreateTicketRequestSchema, ticketData),
        CreateTicketResponseSchema,
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
    }
  });
}

export interface TicketReplyInput {
  content?: string;
  attachments?: readonly TicketAttachmentInput[];
  action?: string;
}

interface TicketNoteInput {
  text?: string;
  attachments?: readonly TicketAttachmentInput[];
}

interface UpdateTicketInput {
  status?: string;
  locked?: boolean;
  hidden?: boolean;
  tags?: string[];
  assignedTo?: string[];
  data?: JsonObject;
  newReply?: TicketReplyInput;
  newNote?: TicketNoteInput;
}

interface UpdateTicketVariables {
  id: string;
  data: UpdateTicketInput;
  author?: string;
}

function toAddNoteRequest({ attachments, ...fields }: TicketNoteInput) {
  return create(AddNoteRequestSchema, { ...fields, attachments: ticketAttachmentStructs(attachments) });
}

export function toAddReplyRequest({ attachments, ...fields }: TicketReplyInput): AddReplyRequest {
  return create(AddReplyRequestSchema, { ...fields, attachments: ticketAttachmentStructs(attachments) });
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
    queryKey: [...PANEL_TICKETS_QUERY_ROOT, 'media', ids] as const,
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

const UPDATE_TICKET_MUTATION_KEY = ['updateTicket'] as const;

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

function invalidateTicketCollections(exceptTicketId: string) {
  void queryClient.invalidateQueries({
    queryKey: PANEL_TICKETS_QUERY_ROOT,
    predicate: (query) => query.queryKey[1] !== exceptTicketId,
  });
  void queryClient.invalidateQueries({ queryKey: TICKET_COUNTS_QUERY_ROOT });
}

function isOnlyPendingTicketUpdate(): boolean {
  return queryClient.isMutating({ mutationKey: UPDATE_TICKET_MUTATION_KEY }) <= 1;
}

function pendingReply(reply: TicketReplyInput, author: string, created: number): PanelTicketReply {
  return {
    id: '',
    name: author,
    avatar: '',
    content: reply.content ?? '',
    type: 'staff',
    created,
    staff: true,
    action: reply.action ?? '',
    attachments: parseAttachments(reply.attachments ?? []),
  };
}

function pendingNote(note: TicketNoteInput, author: string, date: number): PanelTicketNote {
  return {
    text: note.text ?? '',
    issuerName: author,
    date,
    attachments: parseAttachments(note.attachments ?? []),
  };
}

function withPendingUpdate(ticket: PanelTicket, update: UpdateTicketInput, author: string, now: number): PanelTicket {
  return {
    ...ticket,
    status: update.status ?? ticket.status,
    locked: update.locked ?? ticket.locked,
    hidden: update.hidden ?? ticket.hidden,
    tags: update.tags ?? ticket.tags,
    assignedTo: update.assignedTo ?? ticket.assignedTo,
    messages: update.newReply ? [...ticket.messages, pendingReply(update.newReply, author, now)] : ticket.messages,
    notes: update.newNote ? [...ticket.notes, pendingNote(update.newNote, author, now)] : ticket.notes,
  };
}

export function useUpdateTicket() {
  return useMutation({
    mutationKey: UPDATE_TICKET_MUTATION_KEY,
    onMutate: async ({ id, data, author }: UpdateTicketVariables) => {
      const queryKey = cachedTicketQueryKey(id);
      await queryClient.cancelQueries({ queryKey });
      const previous = queryClient.getQueryData(queryKey);
      if (previous) {
        queryClient.setQueryData(queryKey, withPendingUpdate(previous, data, author ?? '', Date.now()));
      }
      return { previous };
    },
    onError: (_error, { id }, context) => {
      const queryKey = cachedTicketQueryKey(id);
      if (context?.previous && isOnlyPendingTicketUpdate()) {
        queryClient.setQueryData(queryKey, context.previous);
      }
      void queryClient.invalidateQueries({ queryKey });
    },
    mutationFn: async ({ id, data }: UpdateTicketVariables) => {
      const { newReply, newNote, assignedTo, ...fields } = data;
      const request = create(UpdateTicketRequestSchema, {
        ...fields,
        ...optionalField('newReply', newReply === undefined ? undefined : toAddReplyRequest(newReply)),
        ...optionalField('newNote', newNote === undefined ? undefined : toAddNoteRequest(newNote)),
        ...optionalField('assignees', assignedTo === undefined ? undefined : create(TicketAssigneesSchema, { names: assignedTo })),
      });
      const response = await protoSend(
        'PATCH',
        panelTicketPath(id),
        UpdateTicketRequestSchema,
        request,
        TicketResponseSchema,
      );
      return mapPanelTicket(response);
    },
    onSuccess: (ticket, { id }) => {
      const queryKey = cachedTicketQueryKey(id);
      if (isOnlyPendingTicketUpdate()) {
        queryClient.setQueryData(queryKey, ticket);
      } else {
        void queryClient.invalidateQueries({ queryKey });
      }
      invalidateTicketCollections(id);
    }
  });
}

function withTags(id: string, tags: (current: readonly string[]) => string[]) {
  const queryKey = cachedTicketQueryKey(id);
  const previous = queryClient.getQueryData(queryKey);
  if (previous) {
    const next: PanelTicket = { ...previous, tags: tags(previous.tags) };
    queryClient.setQueryData(queryKey, next);
  }
  return { previous };
}

function restoreTags(id: string, previous: PanelTicket | null | undefined) {
  if (previous) {
    queryClient.setQueryData(cachedTicketQueryKey(id), previous);
  }
}

function settleTags(id: string, tags: string[]) {
  const queryKey = cachedTicketQueryKey(id);
  const current = queryClient.getQueryData(queryKey);
  if (current) {
    const next: PanelTicket = { ...current, tags };
    queryClient.setQueryData(queryKey, next);
  }
  invalidateTicketCollections(id);
}

export function useAddTicketTag() {
  return useMutation({
    mutationFn: async ({ id, tag }: { id: string, tag: string }) => {
      const response = await protoSend(
        'POST',
        `${panelTicketPath(id)}/tags`,
        AddTagRequestSchema,
        create(AddTagRequestSchema, { tag }),
        TicketTagsResponseSchema,
      );
      return response.tags;
    },
    onMutate: async ({ id, tag }) => {
      await queryClient.cancelQueries({ queryKey: cachedTicketQueryKey(id) });
      return withTags(id, (current) => (current.includes(tag) ? [...current] : [...current, tag]));
    },
    onError: (_error, { id }, context) => {
      restoreTags(id, context?.previous);
    },
    onSuccess: (tags, { id }) => {
      settleTags(id, tags);
    },
  });
}

export function useRemoveTicketTag() {
  return useMutation({
    mutationFn: async ({ id, tag }: { id: string, tag: string }) => {
      const response = await protoFetch(
        TicketTagsResponseSchema,
        `${panelTicketPath(id)}/tags/${encodeURIComponent(tag)}`,
        { method: 'DELETE' },
      );
      return response.tags;
    },
    onMutate: async ({ id, tag }) => {
      await queryClient.cancelQueries({ queryKey: cachedTicketQueryKey(id) });
      return withTags(id, (current) => current.filter((candidate) => candidate !== tag));
    },
    onError: (_error, { id }, context) => {
      restoreTags(id, context?.previous);
    },
    onSuccess: (tags, { id }) => {
      settleTags(id, tags);
    },
  });
}

const TICKET_ALREADY_SUBMITTED = 'TICKET_ALREADY_SUBMITTED';

function refreshWhenAccessExpired(error: Error, { id }: { id: string }) {
  if (error instanceof ProtoHttpError && error.status === 403) {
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
      const request = toAddReplyRequest(reply);

      return postPublicRecord(
        'tickets',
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
        'tickets',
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
    mutationFn: async (ticketId: string) => requestPublicVerification('tickets', ticketId)
  });
}

export function useVerifyTicketCode() {
  return useMutation({
    mutationFn: async ({ ticketId, code }: { ticketId: string, code: string }) =>
      verifyPublicCode('tickets', ticketId, code),
    onSuccess: async (_data, { ticketId }) => queryClient.invalidateQueries({ queryKey: publicTicketQueryKey(ticketId) }),
  });
}

const PENDING_MEDIA_REFRESH_MS = 5_000;
const PENDING_MEDIA_MAX_REFRESHES = 60;

function hasPendingMedia(ticket: PanelTicket | null | undefined): boolean {
  return ticket?.media.some((entry) => entry.status === 'pending') ?? false;
}

export function usePanelTicket(id: string) {
  return useQuery({
    ...panelTicketQuery(id),
    enabled: !!id,
    refetchOnWindowFocus: true,
    refetchInterval: (query) => (hasPendingMedia(query.state.data) && query.state.dataUpdateCount < PENDING_MEDIA_MAX_REFRESHES
      ? PENDING_MEDIA_REFRESH_MS
      : false),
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

export function useTicketStatusCounts(options?: {
  search?: string;
  types?: string[];
  labels?: string[];
  assignees?: string[];
  media?: readonly MediaKindId[];
  automod?: boolean;
}) {
  const { search = '', types = [], labels = [], assignees = [], media = [], automod = false } = options ?? {};

  return useQuery({
    queryKey: ticketCountsQueryKey({ search, types, labels, assignees, media, automod }),
    queryFn: async (): Promise<{ open: number; closed: number }> => {
      const params = new URLSearchParams();
      if (search) params.append('search', search);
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

      const response = await protoFetch(TicketCountsResponseSchema, `${TICKET_COUNTS_PATH}?${params.toString()}`);
      return { open: toNum(response.open), closed: toNum(response.closed) };
    },
    staleTime: 30000,
    refetchOnWindowFocus: true,
    placeholderData: keepPreviousData,
  });
}

export function useBulkUpdateTickets() {
  return useMutation({
    mutationFn: async (request: {
      ticketIds: string[];
      locked?: boolean;
      addLabels?: string[];
      removeLabels?: string[];
      assignTo?: string;
    }) =>
      protoSend(
        'POST',
        `${PANEL_TICKETS_PATH}/bulk`,
        BulkTicketUpdateRequestSchema,
        create(BulkTicketUpdateRequestSchema, request),
        BulkTicketUpdateResponseSchema,
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
      void queryClient.invalidateQueries({ queryKey: TICKET_COUNTS_QUERY_ROOT });
    },
  });
}

export function useApplyTicketAiSuggestion() {
  return useMutation({
    mutationFn: async ({ ticketId }: { ticketId: string, reportedPlayerUuid: string }) =>
      protoSend(
        'POST',
        `${PANEL_TICKETS_PATH}/${encodeURIComponent(ticketId)}/ai-suggestion/apply`,
        ApplyAIPunishmentRequestSchema,
        create(ApplyAIPunishmentRequestSchema, {}),
        AISuggestionActionResponseSchema,
      ),
    onSuccess: async (_data, { ticketId, reportedPlayerUuid }) => {
      invalidateTicketCollections(ticketId);
      if (reportedPlayerUuid) {
        void queryClient.invalidateQueries({ queryKey: playerQueryKey(reportedPlayerUuid) });
      }
      await queryClient.invalidateQueries({ queryKey: cachedTicketQueryKey(ticketId) });
    },
  });
}

export function useDismissTicketAiSuggestion() {
  return useMutation({
    mutationFn: async ({ ticketId }: { ticketId: string, reportedPlayerUuid: string, punishmentId: string | undefined }) =>
      protoFetch(
        AISuggestionActionResponseSchema,
        `${PANEL_TICKETS_PATH}/${encodeURIComponent(ticketId)}/ai-suggestion/dismiss`,
        { method: 'POST' },
      ),
    onSuccess: async (_data, { ticketId, reportedPlayerUuid, punishmentId }) => {
      if (punishmentId !== undefined) {
        invalidatePunishmentQueries(reportedPlayerUuid, punishmentId);
      }
      await queryClient.invalidateQueries({ queryKey: cachedTicketQueryKey(ticketId) });
    },
  });
}
