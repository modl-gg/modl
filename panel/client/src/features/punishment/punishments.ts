import { useCallback } from 'react';
import { keepPreviousData, queryOptions, useQuery, useMutation } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import { queryClient } from '@/api/query-client';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { protoFetch, protoSend, protoFetchOrNull } from '@/api/proto-fetch';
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
} from '@proto/modl/v1/punishment_panel_pb.ts';
import { mapPunishment } from '@/features/punishment/punishment-mapping';
import { isCustomPunishmentOrdinal } from '@/features/punishment/manual-punishments';
import type { OffenseLevel } from '@/features/punishment/punishment-durations';
import type { PunishmentApplicationRequest } from '@/features/punishment/issue/punishment-request';
import {
  createPunishmentRequest,
  modificationRequest,
  type PunishmentModificationInput,
  type ReportReplyInput,
} from '@/features/punishment/issue/punishment-wire';
import {
  invalidateTargets,
  punishmentInvalidationTargets,
  TICKET_TARGETS,
} from '@/api/realtime/realtime-invalidation-targets';
import {
  PanelLinkedBansResponseSchema,
} from '@proto/modl/v1/player_panel_pb.ts';
import {
  PanelPunishmentTypesResponseSchema,
} from '@proto/modl/v1/settings_pb.ts';
import type { QueryGate } from '@/api/query-gate';
import {
  PANEL_PUNISHMENTS_PATH,
  PUNISHMENT_TYPES_PATH,
  activePunishmentSearchQueryKey,
  linkedBansQueryKey,
  punishmentQueryKey,
} from './punishment-query-keys';
import { PANEL_PLAYERS_PATH, punishmentPreviewQueryKey } from '@/features/player/player-query-keys';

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

interface PunishmentTarget {
  readonly uuid: string;
  readonly punishmentId: string;
}

function punishmentPath({ uuid, punishmentId }: PunishmentTarget): string {
  return `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/punishments/${encodeURIComponent(punishmentId)}`;
}

function refreshPunishment({ uuid, punishmentId }: PunishmentTarget): void {
  void invalidateTargets(queryClient, punishmentInvalidationTargets(punishmentId, uuid));
}

function refreshTickets(): void {
  void invalidateTargets(queryClient, TICKET_TARGETS);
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
      void invalidateTargets(queryClient, punishmentInvalidationTargets(undefined, variables.uuid));
      refreshTickets();
    }
  });
}

export function useModifyPunishment() {
  return useMutation({
    mutationFn: async ({ uuid, punishmentId, ...modification }: PunishmentTarget & PunishmentModificationInput) =>
      protoSend(
        'POST',
        `${punishmentPath({ uuid, punishmentId })}/modifications`,
        PanelAddModificationRequestSchema,
        modificationRequest(modification),
        SimpleResponseSchema,
      ),
    onSuccess: (_data, variables) => {
      refreshPunishment(variables);
      if (variables.appealTicketId !== undefined) refreshTickets();
    }
  });
}

export function useConfirmAutomatedPunishment() {
  return useMutation({
    mutationFn: async ({ uuid, punishmentId }: { uuid: string, punishmentId: string }) =>
      protoSend(
        'POST',
        `${punishmentPath({ uuid, punishmentId })}/confirm`,
        ConfirmAutomatedPunishmentRequestSchema,
        create(ConfirmAutomatedPunishmentRequestSchema, {}),
        SimpleResponseSchema,
      ),
    onSuccess: (_data, variables) => {
      refreshPunishment(variables);
      refreshTickets();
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
        `${punishmentPath({ uuid, punishmentId })}/notes`,
        PanelAddPunishmentNoteRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      refreshPunishment(variables);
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
        `${punishmentPath({ uuid, punishmentId })}/evidence`,
        PanelAddEvidenceRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      refreshPunishment(variables);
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
        `${punishmentPath({ uuid, punishmentId })}/tickets`,
        ModifyPunishmentTicketsRequestSchema,
        request,
        SimpleResponseSchema,
      );
    },
    onSuccess: (_data, variables) => {
      refreshPunishment(variables);
      refreshTickets();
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

export function usePunishmentById(punishmentId: string | null, { enabled = true }: QueryGate = {}) {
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
    enabled: enabled && !!punishmentId,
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
    queryKey: [PUNISHMENT_TYPES_PATH] as const,
    queryFn: async () => {
      const response = await protoFetch(PanelPunishmentTypesResponseSchema, PUNISHMENT_TYPES_PATH);
      return response.punishmentTypes;
    },
    staleTime: 1000 * 60 * 5,
  });
}

export function usePunishmentTypes({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...punishmentTypesQuery(), enabled, refetchOnWindowFocus: false });
}
