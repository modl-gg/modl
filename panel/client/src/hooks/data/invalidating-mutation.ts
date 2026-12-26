import { useMutation, useQueryClient, type QueryClient, type QueryKey } from '@tanstack/react-query';
import { apiErrorCode } from '@/lib/http-error';

interface StaleRecordRefusal {
  readonly staleRecordCode?: string;
}

export async function invalidateQueryKeys(
  queryClient: Pick<QueryClient, 'invalidateQueries'>,
  queryKeys: readonly QueryKey[],
): Promise<void> {
  await Promise.all(queryKeys.map(async (queryKey) => queryClient.invalidateQueries({ queryKey })));
}

export function useInvalidatingMutation<TInput>(
  queryKeys: readonly QueryKey[],
  send: (input: TInput) => Promise<unknown>,
  { staleRecordCode }: StaleRecordRefusal = {},
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: TInput) => {
      await send(input);
    },
    onSuccess: async () => invalidateQueryKeys(queryClient, queryKeys),
    onError: (error) => {
      if (staleRecordCode !== undefined && apiErrorCode(error) === staleRecordCode) void invalidateQueryKeys(queryClient, queryKeys);
    },
  });
}
