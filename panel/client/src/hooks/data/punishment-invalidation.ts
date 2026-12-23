import { queryClient } from '../../lib/queryClient';
import { PUNISHMENT_SUMMARY_QUERY_ROOTS } from './audit-query-keys';
import { invalidateQueryKeys } from './invalidating-mutation';
import { playerQueryKey } from './player-query-keys';
import { punishmentQueryKey } from './punishment-query-keys';

export function invalidatePunishmentSummaries(): void {
  void invalidateQueryKeys(queryClient, PUNISHMENT_SUMMARY_QUERY_ROOTS);
}

export function invalidatePunishmentQueries(playerUuid: string, punishmentId: string): void {
  void queryClient.invalidateQueries({ queryKey: playerQueryKey(playerUuid) });
  void queryClient.invalidateQueries({ queryKey: punishmentQueryKey(punishmentId) });
  invalidatePunishmentSummaries();
}
