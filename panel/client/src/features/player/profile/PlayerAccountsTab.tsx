import { LinkedAccounts } from './LinkedAccounts';
import { PlayerAddresses } from './PlayerAddresses';
import { PreviousNames } from './PreviousNames';
import type { PlayerProfile } from './player-profile';
import type { PlayerProfileState } from './use-player-profile';

interface PlayerAccountsTabProps {
  readonly state: PlayerProfileState;
  readonly profile: PlayerProfile;
  readonly onOpenPlayer: (uuid: string, username: string) => void;
}

export function PlayerAccountsTab({ state, profile, onOpenPlayer }: PlayerAccountsTabProps) {
  return (
    <div className="space-y-9">
      <LinkedAccounts
        linkedAccounts={profile.linkedAccounts}
        load={state.linkedAccountsLoad}
        isLoading={state.isLoadingLinkedAccounts}
        isSearching={state.isSearchingLinkedAccounts}
        searchFailed={state.linkedAccountSearchFailed}
        onRetrySearch={state.refreshLinkedAccounts}
        onOpenPlayer={onOpenPlayer}
      />
      <PreviousNames names={profile.previousNames} />
      <PlayerAddresses addresses={profile.addresses} />
    </div>
  );
}
