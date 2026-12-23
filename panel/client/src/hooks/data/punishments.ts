import { useCallback } from 'react';
import { keepPreviousData, queryOptions, useQuery, useMutation } from '@tanstack/react-query';
import { create, type JsonObject } from '@bufbuild/protobuf';
import { queryClient } from '../../lib/queryClient';
import { useDebouncedValue } from '../use-debounced-value';
import i18n from '@/lib/i18n';
import { protoFetch, protoSend, protoFetchOrNull } from '@/lib/proto-fetch';
import { SimpleResponseSchema } from '@proto/modl/v1/common_pb.ts';
import {
  ModifyPunishmentTicketsRequestSchema,
  PunishmentResponseSchema,
  PunishmentPreviewResponseSchema,
} from '@proto/modl/v1/punishment_pb.ts';
import {
  PanelCreatePunishmentRequestSchema,
  PanelAddModificationRequestSchema,
  PanelAddPunishmentNoteRequestSchema,
  PanelAddEvidenceRequestSchema,
  ConfirmAutomatedPunishmentRequestSchema,
  PunishmentSearchResultsResponseSchema,
  type PanelCreatePunishmentRequest,
} from '@proto/modl/v1/punishment_panel_pb.ts';
import { mapPunishment } from '@/lib/punishment-mapping';
import { definedJsonFields } from '@/lib/proto-ui';
import { isCustomPunishmentOrdinal } from '@/lib/manual-punishments';
import type { OffenseLevel } from '@/lib/punishment-preview';
import {
  durationToMilliseconds,
  type PunishmentApplicationData,
  type PunishmentApplicationRequest,
  type PunishmentFormDuration,
} from '@/lib/punishment-request';
import {
  PanelLinkedBansResponseSchema,
} from '@proto/modl/v1/player_panel_pb.ts';
import {
  PanelPunishmentTypesResponseSchema,
} from '@proto/modl/v1/settings_pb.ts';
import type { QueryGate } from './query-gate';
import { PUNISHMENT_SUMMARY_QUERY_ROOTS } from './audit-query-keys';
import {
  PANEL_PUNISHMENTS_PATH,
  activePunishmentSearchQueryKey,
  linkedBansQueryKey,
  punishmentQueryKey,
} from './punishment-query-keys';
import { PANEL_TICKETS_QUERY_ROOT } from './ticket-query-keys';
import { PANEL_PLAYERS_PATH, playerQueryKey, punishmentPreviewQueryKey } from './player-query-keys';
import { invalidateQueryKeys } from './invalidating-mutation';
import { toAddReplyRequest, type TicketReplyInput } from './tickets';

const ACTIVE_PUNISHMENT_SEARCH_MIN_LENGTH = 2;
const ACTIVE_PUNISHMENT_SEARCH_DEBOUNCE_MS = 300;

export interface ActivePunishmentSearchResult {
  readonly id: string;
  readonly playerName: string | undefined;
  readonly status: string;
  readonly typeOrdinal: number;
}

export type ActivePunishmentSearch =
  | { readonly state: 'inactive' }
  | { readonly state: 'pending' }
  | { readonly state: 'failed'; readonly retry: () => void }
  | { readonly state: 'settled'; readonly results: readonly ActivePunishmentSearchResult[] };

const INACTIVE_ACTIVE_PUNISHMENT_SEARCH: ActivePunishmentSearch = { state: 'inactive' };
const PENDING_ACTIVE_PUNISHMENT_SEARCH: ActivePunishmentSearch = { state: 'pending' };

function invalidatePunishmentSummaries(): void {
  void invalidateQueryKeys(queryClient, PUNISHMENT_SUMMARY_QUERY_ROOTS);
}

function invalidatePunishmentQueries(playerUuid: string, punishmentId: string): void {
  void queryClient.invalidateQueries({ queryKey: playerQueryKey(playerUuid) });
  void queryClient.invalidateQueries({ queryKey: punishmentQueryKey(punishmentId) });
  invalidatePunishmentSummaries();
}

export function usePunishmentPreview(uuid: string | undefined, typeOrdinal: number | undefined, offenseLevel?: OffenseLevel) {
  return useQuery({
    queryKey: punishmentPreviewQueryKey(uuid, typeOrdinal, offenseLevel ?? null),
    queryFn: async () => {
      if (uuid === undefined || typeOrdinal === undefined) return null;
      const query = new URLSearchParams({ typeOrdinal: String(typeOrdinal) });
      if (offenseLevel !== undefined) query.set('offenseLevel', offenseLevel);
      return protoFetchOrNull(
        PunishmentPreviewResponseSchema,
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/preview?${query.toString()}`,
      );
    },
    enabled: uuid !== undefined && uuid !== '' && typeOrdinal !== undefined && isCustomPunishmentOrdinal(typeOrdinal),
    staleTime: 15_000,
  });
}

function punishmentDataJson(data: PunishmentApplicationData): JsonObject {
  return definedJsonFields({
    silent: data.silent,
    altBlocking: data.altBlocking,
    wipeAfterExpiry: data.wipeAfterExpiry,
    linkedBanId: data.linkedBanId,
  });
}

export interface ReportReplyInput {
  readonly ticketId: string;
  readonly reply: TicketReplyInput;
}

function createPunishmentRequest(
  request: PunishmentApplicationRequest,
  reportReply: ReportReplyInput | undefined,
): PanelCreatePunishmentRequest {
  return create(PanelCreatePunishmentRequestSchema, {
    typeOrdinal: request.typeOrdinal,
    reason: request.reason,
    duration: request.duration === undefined ? undefined : BigInt(request.duration),
    severity: request.severity,
    status: request.status,
    notes: request.notes.map((note) => ({ text: note.text })),
    evidence: request.evidence.map((item) => ({
      text: item.text,
      type: item.type,
      fileUrl: item.fileUrl,
      fileName: item.fileName,
      fileType: item.fileType,
      fileSize: item.fileSize === undefined ? undefined : BigInt(item.fileSize),
    })),
    attachedTicketIds: [...request.attachedTicketIds],
    data: punishmentDataJson(request.data),
    reportReply: reportReply === undefined
      ? undefined
      : { ticketId: reportReply.ticketId, reply: toAddReplyRequest(reportReply.reply) },
  });
}

export function useApplyPunishment() {
  return useMutation({
    mutationFn: async ({ uuid, request, reportReply }: {
      uuid: string;
      request: PunishmentApplicationRequest;
      reportReply?: ReportReplyInput | undefined;
    }) => {
      return protoSend(
        'POST',
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments`,
        PanelCreatePunishmentRequestSchema,
        createPunishmentRequest(request, reportReply),
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      void queryClient.invalidateQueries({ queryKey: playerQueryKey(variables.uuid) });
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
      invalidatePunishmentSummaries();
    }
  });
}

function finiteDurationMillis(duration: PunishmentFormDuration): bigint {
  const millis = durationToMilliseconds(duration);
  if (millis === null) {
    throw new Error(i18n.t('punishment.invalidDurationDesc'));
  }
  return BigInt(Math.trunc(millis));
}

export function useModifyPunishment() {
  return useMutation({
    mutationFn: async ({
      uuid,
      punishmentId,
      modificationType,
      reason,
      newDuration,
      appealTicketId,
      appealReply
    }: {
      uuid: string,
      punishmentId: string,
      modificationType: string,
      reason?: string | undefined,
      newDuration?: { value: number; unit: string } | undefined,
      appealTicketId?: string | undefined,
      appealReply?: TicketReplyInput | undefined
    }) => {
      const request = create(PanelAddModificationRequestSchema, {
        type: modificationType
      });

      if (reason !== undefined) {
        request.reason = reason;
      }

      if (appealTicketId) {
        request.appealTicketId = appealTicketId;
      }

      if (appealReply !== undefined) {
        request.appealReply = toAddReplyRequest(appealReply);
      }

      if ((modificationType === 'MANUAL_DURATION_CHANGE' || modificationType === 'APPEAL_DURATION_CHANGE') && newDuration) {
        request.effectiveDuration = finiteDurationMillis(newDuration);
      }

      return protoSend(
        'POST',
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/${encodeURIComponent(punishmentId)}/modifications`,
        PanelAddModificationRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      invalidatePunishmentQueries(variables.uuid, variables.punishmentId);
      if (variables.appealTicketId !== undefined) {
        void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
      }
    }
  });
}

export function useConfirmAutomatedPunishment() {
  return useMutation({
    mutationFn: async ({ uuid, punishmentId }: { uuid: string, punishmentId: string }) =>
      protoSend(
        'POST',
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/${encodeURIComponent(punishmentId)}/confirm`,
        ConfirmAutomatedPunishmentRequestSchema,
        create(ConfirmAutomatedPunishmentRequestSchema, {}),
        SimpleResponseSchema,
      ),
    onSuccess: (_data, variables) => {
      invalidatePunishmentQueries(variables.uuid, variables.punishmentId);
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
    },
  });
}

export function useAddPunishmentNote() {
  return useMutation({
    mutationFn: async ({
      uuid,
      punishmentId,
      noteText
    }: {
      uuid: string,
      punishmentId: string,
      noteText: string
    }) => {
      const request = create(PanelAddPunishmentNoteRequestSchema, {
        text: noteText,
      });

      return protoSend(
        'POST',
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/${encodeURIComponent(punishmentId)}/notes`,
        PanelAddPunishmentNoteRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      invalidatePunishmentQueries(variables.uuid, variables.punishmentId);
    }
  });
}

export interface PunishmentEvidenceSubmission {
  readonly type: 'file' | 'url' | 'text';
  readonly text: string;
  readonly url?: string | undefined;
  readonly fileName?: string | undefined;
  readonly fileType?: string | undefined;
  readonly fileSize?: number | undefined;
}

export function useAddPunishmentEvidence() {
  return useMutation({
    mutationFn: async ({
      uuid,
      punishmentId,
      evidence
    }: {
      uuid: string,
      punishmentId: string,
      evidence: PunishmentEvidenceSubmission
    }) => {
      const request = create(PanelAddEvidenceRequestSchema, {
        text: evidence.text,
        type: evidence.type,
        url: evidence.url,
        fileName: evidence.fileName,
        fileType: evidence.fileType,
        fileSize: evidence.fileSize === undefined ? undefined : BigInt(evidence.fileSize),
      });

      return protoSend(
        'POST',
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/${encodeURIComponent(punishmentId)}/evidence`,
        PanelAddEvidenceRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      invalidatePunishmentQueries(variables.uuid, variables.punishmentId);
    }
  });
}

export function useModifyPunishmentTickets() {
  return useMutation({
    mutationFn: async ({
      uuid,
      punishmentId,
      addTicketIds,
      removeTicketIds,
      modifyAssociatedTickets
    }: {
      uuid: string,
      punishmentId: string,
      addTicketIds?: string[],
      removeTicketIds?: string[],
      modifyAssociatedTickets: boolean
    }) => {
      const request = create(ModifyPunishmentTicketsRequestSchema, {
        punishmentId,
        addTicketIds: addTicketIds ?? [],
        removeTicketIds: removeTicketIds ?? [],
        modifyAssociatedTickets
      });

      return protoSend(
        'POST',
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/${encodeURIComponent(punishmentId)}/tickets`,
        ModifyPunishmentTicketsRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      invalidatePunishmentQueries(variables.uuid, variables.punishmentId);
      void queryClient.invalidateQueries({ queryKey: PANEL_TICKETS_QUERY_ROOT });
    }
  });
}

async function searchActivePunishments(query: string, signal: AbortSignal): Promise<ActivePunishmentSearchResult[]> {
  const response = await protoFetch(
    PunishmentSearchResultsResponseSchema,
    `${PANEL_PUNISHMENTS_PATH}/search?q=${encodeURIComponent(query)}&activeOnly=true`,
    { signal },
  );
  return response.results.map((result) => ({
    id: result.id,
    playerName: result.playerName,
    status: result.status,
    typeOrdinal: result.typeOrdinal,
  }));
}

export function useActivePunishmentSearch(query: string): ActivePunishmentSearch {
  const trimmedQuery = query.trim();
  const debouncedQuery = useDebouncedValue(trimmedQuery, ACTIVE_PUNISHMENT_SEARCH_DEBOUNCE_MS);
  const enabled = trimmedQuery.length >= ACTIVE_PUNISHMENT_SEARCH_MIN_LENGTH
    && debouncedQuery.length >= ACTIVE_PUNISHMENT_SEARCH_MIN_LENGTH;
  const search = useQuery({
    queryKey: activePunishmentSearchQueryKey(debouncedQuery),
    queryFn: async ({ signal }) => searchActivePunishments(debouncedQuery, signal),
    enabled,
    placeholderData: keepPreviousData,
  });
  const { refetch } = search;
  const retry = useCallback(() => { void refetch(); }, [refetch]);

  if (!enabled) return INACTIVE_ACTIVE_PUNISHMENT_SEARCH;
  if (search.isError && search.data === undefined) return { state: 'failed', retry };
  if (search.data === undefined) return PENDING_ACTIVE_PUNISHMENT_SEARCH;
  return { state: 'settled', results: search.data };
}

export function usePunishmentById(punishmentId: string | null) {
  return useQuery({
    queryKey: punishmentQueryKey(punishmentId),
    queryFn: async () => {
      if (!punishmentId) return null;
      const response = await protoFetchOrNull(
        PunishmentResponseSchema,
        `${PANEL_PUNISHMENTS_PATH}/${encodeURIComponent(punishmentId)}`,
      );
      return response ? mapPunishment(response) : null;
    },
    enabled: !!punishmentId,
    staleTime: 30000,
  });
}

export function useLinkedBansForPunishment(punishmentId: string | null) {
  return useQuery({
    queryKey: linkedBansQueryKey(punishmentId),
    queryFn: async () => {
      if (!punishmentId) return [];
      const response = await protoFetchOrNull(
        PanelLinkedBansResponseSchema,
        `${PANEL_PUNISHMENTS_PATH}/${encodeURIComponent(punishmentId)}/linked-bans`,
      );
      return response?.linkedBans ?? [];
    },
    enabled: !!punishmentId,
    staleTime: 30000,
  });
}

export function punishmentTypesQuery() {
  return queryOptions({
    queryKey: ['/v1/panel/settings/punishment-types'],
    queryFn: async () => {
      const response = await protoFetch(
        PanelPunishmentTypesResponseSchema,
        '/v1/panel/settings/punishment-types',
      );
      return response.punishmentTypes;
    },
    staleTime: 1000 * 60 * 5,
  });
}

export function usePunishmentTypes({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...punishmentTypesQuery(), enabled, refetchOnWindowFocus: false });
}
