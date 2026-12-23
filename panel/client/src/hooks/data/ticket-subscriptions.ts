import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { protoFetch } from '@/lib/proto-fetch';
import {
  SubscriptionUpdatesResponseSchema,
  type SubscriptionUpdateResponse,
  DeleteTicketSubscriptionResponseSchema,
  MarkSubscriptionUpdateReadResponseSchema,
  MarkTicketSubscriptionReadResponseSchema,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { invalidateQueryKeys } from './invalidating-mutation';
import type { QueryGate } from './query-gate';
import {
  TICKET_UPDATES_QUERY_ROOTS,
  assignedTicketUpdatesQueryKey,
  subscribedTicketUpdatesQueryKey,
} from './ticket-query-keys';
import { toNum } from '@/lib/proto-ui';

function withIsoReplyAt(update: SubscriptionUpdateResponse) {
  return { ...update, replyAt: new Date(toNum(update.replyAt)).toISOString() };
}

export type TicketSubscriptionUpdate = ReturnType<typeof withIsoReplyAt>;

export function useTicketSubscriptionUpdates(limit = 10) {
  return useQuery({
    queryKey: subscribedTicketUpdatesQueryKey(limit),
    queryFn: async () => {
      const response = await protoFetch(
        SubscriptionUpdatesResponseSchema,
        `/v1/panel/ticket-subscriptions/updates?limit=${limit}`,
      );
      return response.updates.map(withIsoReplyAt);
    },
    staleTime: 30 * 1000,
    refetchOnWindowFocus: true,
  });
}

export function useUnsubscribeFromTicket() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (ticketId: string) =>
      protoFetch(
        DeleteTicketSubscriptionResponseSchema,
        `/v1/panel/ticket-subscriptions/${encodeURIComponent(ticketId)}`,
        { method: 'DELETE' },
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['/v1/panel/ticket-subscriptions'] });
      void invalidateQueryKeys(queryClient, TICKET_UPDATES_QUERY_ROOTS);
    },
  });
}

export function useMarkSubscriptionUpdateAsRead() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (updateId: string) =>
      protoFetch(
        MarkSubscriptionUpdateReadResponseSchema,
        `/v1/panel/ticket-subscriptions/updates/${encodeURIComponent(updateId)}/read`,
        { method: 'POST' },
      ),
    onSuccess: () => {
      void invalidateQueryKeys(queryClient, TICKET_UPDATES_QUERY_ROOTS);
    },
  });
}

export function useMarkTicketAsRead() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: async (ticketId: string) =>
      protoFetch(
        MarkTicketSubscriptionReadResponseSchema,
        `/v1/panel/ticket-subscriptions/tickets/${encodeURIComponent(ticketId)}/read`,
        { method: 'POST' },
      ),
    onSuccess: () => {
      void invalidateQueryKeys(queryClient, TICKET_UPDATES_QUERY_ROOTS);
    },
  });
}

export function useAssignedTicketUpdates(limit = 10, { enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: assignedTicketUpdatesQueryKey(limit),
    enabled,
    queryFn: async () => {
      const response = await protoFetch(
        SubscriptionUpdatesResponseSchema,
        `/v1/panel/ticket-subscriptions/assigned-updates?limit=${limit}`,
      );
      return response.updates.map(withIsoReplyAt);
    },
    staleTime: 30 * 1000,
    refetchOnWindowFocus: false,
  });
}
