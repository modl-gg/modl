import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { protoFetch } from '@/lib/proto-fetch';
import {
  SubscriptionUpdatesResponseSchema,
  type SubscriptionUpdateResponse,
  DeleteTicketSubscriptionResponseSchema,
  MarkSubscriptionUpdateReadResponseSchema,
  MarkTicketSubscriptionReadResponseSchema,
} from '@proto/modl/v1/ticket_pb.ts';

function withIsoReplyAt(update: SubscriptionUpdateResponse) {
  return { ...update, replyAt: new Date(Number(update.replyAt)).toISOString() };
}

export type TicketSubscriptionUpdate = ReturnType<typeof withIsoReplyAt>;

export function useTicketSubscriptionUpdates(limit = 10) {
  return useQuery({
    queryKey: ['/v1/panel/ticket-subscriptions/updates', limit],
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
      void queryClient.invalidateQueries({ queryKey: ['/v1/panel/ticket-subscriptions/updates'] });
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
      void queryClient.invalidateQueries({ queryKey: ['/v1/panel/ticket-subscriptions/updates'] });
      void queryClient.invalidateQueries({ queryKey: ['/v1/panel/ticket-subscriptions/assigned-updates'] });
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
      void queryClient.invalidateQueries({ queryKey: ['/v1/panel/ticket-subscriptions/updates'] });
      void queryClient.invalidateQueries({ queryKey: ['/v1/panel/ticket-subscriptions/assigned-updates'] });
    },
  });
}

export function useAssignedTicketUpdates(limit = 10) {
  return useQuery({
    queryKey: ['/v1/panel/ticket-subscriptions/assigned-updates', limit],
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
