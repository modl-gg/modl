import { useMutation, useQueryClient, type QueryClient, type QueryKey } from '@tanstack/react-query';
import { apiErrorCode } from '@/api/http-error';

interface StaleRecordRefusal {
  readonly staleRecordCode?: string;
}

export async function invalidateQueryKeys(
  queryClient: Pick<QueryClient, 'invalidateQueries'>,
  queryKeys: readonly QueryKey[],
): Promise<void> {
  await Promise.all(queryKeys.map(async (queryKey) => queryClient.invalidateQueries({ queryKey })));
}

export function useInvalidatingMutation<TInput, TResult>(
  queryKeys: readonly QueryKey[],
  send: (input: TInput) => Promise<TResult>,
  { staleRecordCode }: StaleRecordRefusal = {},
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: send,
    onSuccess: async () => invalidateQueryKeys(queryClient, queryKeys),
    onError: (error) => {
      if (staleRecordCode !== undefined && apiErrorCode(error) === staleRecordCode) void invalidateQueryKeys(queryClient, queryKeys);
    },
  });
}
