import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import {
  SubscriptionUpdatesResponseSchema,
  type SubscriptionUpdateResponse,
  MarkTicketSubscriptionReadResponseSchema,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { protoFetch } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';
import { invalidateQueryKeys } from '@/api/invalidating-mutation';
import type { QueryGate } from '@/api/query-gate';
import { ASSIGNED_TICKET_UPDATES_PATH, TICKET_UPDATES_QUERY_ROOTS, assignedTicketUpdatesQueryKey } from './ticket-query-keys';

function withIsoReplyAt(update: SubscriptionUpdateResponse) {
  return { ...update, replyAt: new Date(toNum(update.replyAt)).toISOString() };
}

export type TicketSubscriptionUpdate = ReturnType<typeof withIsoReplyAt>;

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
        `${ASSIGNED_TICKET_UPDATES_PATH}?limit=${limit}`,
      );
      return response.updates.map(withIsoReplyAt);
    },
    staleTime: 30 * 1000,
    refetchOnWindowFocus: false,
  });
}
