import { useTranslation } from 'react-i18next';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { ProfileSection } from './ProfileSection';
import { Button } from '@/components/ui/Button';
import { refusalText } from '@/api/refusal-messages';
import type { ProfileLoad } from './use-player-profile';
import type { LinkedAccountResponse } from '@proto/modl/v1/player_panel_pb.ts';

interface LinkedAccountsProps {
  readonly linkedAccounts: readonly LinkedAccountResponse[];
  readonly load: ProfileLoad;
  readonly isLoading: boolean;
  readonly isSearching: boolean;
  readonly searchFailed: boolean;
  readonly onRetrySearch: () => void;
  readonly onOpenPlayer: (uuid: string, username: string) => void;
}

function LinkedAccountRow({ account, onOpenPlayer }: { readonly account: LinkedAccountResponse; readonly onOpenPlayer: LinkedAccountsProps['onOpenPlayer'] }) {
  const { t } = useTranslation();
  return (
    <li className="text-sm flex items-center gap-2 flex-wrap">
      <Button
        variant="link"
        size="sm"
        className="h-auto p-0 font-medium"
        disabled={account.minecraftUuid === ''}
        onClick={() => onOpenPlayer(account.minecraftUuid, account.username)}
      >
        {account.username}
      </Button>
      {account.activeBans > 0 && (
        <StatusBadge intent="destructive">
          {t('player.activeBans', { count: account.activeBans })}
        </StatusBadge>
      )}
      {account.activeMutes > 0 && (
        <StatusBadge intent="warning">
          {t('player.activeMutes', { count: account.activeMutes })}
        </StatusBadge>
      )}
    </li>
  );
}

export function LinkedAccounts({ linkedAccounts, load, isLoading, isSearching, searchFailed, onRetrySearch, onOpenPlayer }: LinkedAccountsProps) {
  const { t } = useTranslation();

  const searching = isLoading || isSearching;
  const title = t('player.linkedAccounts');

  if (load.error !== null) {
    return (
      <ProfileSection title={title}>
        <LoadFailure message={refusalText(load.error, t, t('common.unknownError'))} retrying={load.retrying} onRetry={load.retry} />
      </ProfileSection>
    );
  }

  return (
    <ProfileSection title={title} empty={linkedAccounts.length > 0 || searching || searchFailed ? null : t('player.noLinkedAccounts')}>
      {searchFailed && !isSearching && <LoadFailure className="py-3" message={t('player.linkedSearchFailed')} onRetry={onRetrySearch} />}
      {linkedAccounts.length > 0 && (
        <ul className="space-y-2">
          {linkedAccounts.map((account) => (
            <LinkedAccountRow key={account.minecraftUuid || account.username} account={account} onOpenPlayer={onOpenPlayer} />
          ))}
        </ul>
      )}
      {linkedAccounts.length === 0 && searching && (
        <div className="flex justify-center py-2">
          <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
        </div>
      )}
    </ProfileSection>
  );
}
