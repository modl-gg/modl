import { useLayoutEffect } from 'react';
import { useSearch } from 'wouter';
import { useQueryClient } from '@tanstack/react-query';
import { rememberPublicRecordGrant } from '@/features/ticket/public/public-record-access';
import { readSearchParam } from '@/lib/navigation/search-param';
import { publicTicketQueryKey } from '@/features/ticket/tickets';
import { useSearchParamRemover } from '@/lib/navigation/use-search-param';

const RECORD_ACCESS_KEY_PARAM = 'key';

export function usePublicRecordAccessKey(recordId: string | undefined): boolean {
  const search = useSearch();
  const queryClient = useQueryClient();
  const removeFromAddressBar = useSearchParamRemover(RECORD_ACCESS_KEY_PARAM);
  const pendingKey = readSearchParam(search, RECORD_ACCESS_KEY_PARAM);

  useLayoutEffect(() => {
    if (!recordId || !pendingKey) return;
    rememberPublicRecordGrant(recordId, pendingKey, 'access-key');
    queryClient.removeQueries({ queryKey: publicTicketQueryKey(recordId) });
    removeFromAddressBar();
  }, [recordId, pendingKey, queryClient, removeFromAddressBar]);

  return pendingKey === '';
}
