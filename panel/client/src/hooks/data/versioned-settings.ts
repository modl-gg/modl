import { useMutation, useQueryClient, type DataTag, type QueryKey } from '@tanstack/react-query';
import { isStaleOrForbiddenWrite } from '@/lib/http-error';

export const SETTINGS_STALE_MS = 1000 * 60 * 5;

export interface VersionedSettings<T> {
  value: T;
  version: number;
}

export interface SettingsWrite<T> {
  expectedVersion: number;
  value: T;
}

export interface SettingsSaveResult<T> {
  saved: VersionedSettings<T>;
}

export function useVersionedSettingsSave<Input, Data, Result extends Data>(
  queryKey: DataTag<QueryKey, Data, Error>,
  send: (input: Input, commit: (data: Data) => void) => Promise<Result>,
  dependentQueries: readonly QueryKey[] = [],
) {
  const queryClient = useQueryClient();
  const commit = (data: Data) => {
    queryClient.setQueryData(queryKey, data);
  };
  return useMutation({
    mutationFn: async (input: Input) => send(input, commit),
    onSuccess: (saved) => {
      commit(saved);
      for (const dependent of dependentQueries) {
        void queryClient.invalidateQueries({ queryKey: dependent });
      }
    },
    onError: async (error) => {
      if (isStaleOrForbiddenWrite(error)) {
        await queryClient.invalidateQueries({ queryKey });
      }
    },
  });
}
