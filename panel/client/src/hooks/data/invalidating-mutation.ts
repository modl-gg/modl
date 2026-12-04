import { useMutation, useQueryClient, type QueryClient, type QueryKey } from '@tanstack/react-query';

export async function invalidateQueryKeys(
  queryClient: Pick<QueryClient, 'invalidateQueries'>,
  queryKeys: readonly QueryKey[],
): Promise<void> {
  await Promise.all(queryKeys.map(async (queryKey) => queryClient.invalidateQueries({ queryKey })));
}

export function useInvalidatingMutation<TInput>(queryKeys: readonly QueryKey[], send: (input: TInput) => Promise<unknown>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: TInput) => {
      await send(input);
    },
    onSuccess: async () => invalidateQueryKeys(queryClient, queryKeys),
  });
}
