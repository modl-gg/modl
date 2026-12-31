import { useTranslation } from 'react-i18next';
import { ListGroup, ListRow } from '@/components/ui/List';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { ProfileList } from './ProfileList';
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
    <ListRow
      title={account.username}
      onOpen={account.minecraftUuid === '' ? undefined : () => { onOpenPlayer(account.minecraftUuid, account.username); }}
      column={(
        <>
          {account.activeBans > 0 && <StatusBadge intent="destructive">{t('player.activeBans', { count: account.activeBans })}</StatusBadge>}
          {account.activeMutes > 0 && <StatusBadge intent="warning">{t('player.activeMutes', { count: account.activeMutes })}</StatusBadge>}
        </>
      )}
    />
  );
}

export function LinkedAccounts({ linkedAccounts, load, isLoading, isSearching, searchFailed, onRetrySearch, onOpenPlayer }: LinkedAccountsProps) {
  const { t } = useTranslation();
  const title = t('player.linkedAccounts');

  if (load.error !== null) {
    return (
      <ListGroup title={title}>
        <LoadFailure message={refusalText(load.error, t, t('common.unknownError'))} retrying={load.retrying} onRetry={load.retry} />
      </ListGroup>
    );
  }
  if (linkedAccounts.length === 0 && (isLoading || isSearching)) {
    return (
      <ListGroup title={title}>
        <div className="flex justify-center py-4">
          <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
        </div>
      </ListGroup>
    );
  }

  const failure = searchFailed && !isSearching && <LoadFailure className="py-3" message={t('player.linkedSearchFailed')} onRetry={onRetrySearch} />;
  if (linkedAccounts.length === 0 && failure !== false) return <ListGroup title={title}>{failure}</ListGroup>;

  return (
    <ProfileList title={title} count={linkedAccounts.length} empty={t('player.noLinkedAccounts')} notice={failure}>
      {linkedAccounts.map((account) => (
        <LinkedAccountRow key={account.minecraftUuid || account.username} account={account} onOpenPlayer={onOpenPlayer} />
      ))}
    </ProfileList>
  );
}
