import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import PlayerReplaysList from '@/features/player/profile/PlayerReplaysList';
import type { PunishmentFocus } from '@/features/player/player-links';
import type { PlayerProfile } from './player-profile';
import type { PlayerProfileState } from './use-player-profile';
import { PunishmentHistoryTab } from '@/features/punishment/history/PunishmentHistoryTab';
import { PlayerAccountsTab } from './PlayerAccountsTab';
import { PlayerNotesTab } from './PlayerNotesTab';
import { PlayerTicketsTab } from './PlayerTicketsTab';
import { PlayerPunishTab } from './PlayerPunishTab';
import { PlayerVoiceTab } from './PlayerVoiceTab';
import { profileTabOf, visibleProfileTabs, type ProfileTab, type ProfileTabDefinition } from './profile-tabs';

export type ProfileTabSelector = 'list' | 'select';

interface PlayerProfileTabsProps {
  readonly state: PlayerProfileState;
  readonly profile: PlayerProfile;
  readonly tabSelector: ProfileTabSelector;
  readonly focus?: PunishmentFocus | null | undefined;
  readonly onOpenPlayer: (uuid: string, username: string) => void;
}

function TabSelector({ selector, tabs, value, onChange }: {
  readonly selector: ProfileTabSelector;
  readonly tabs: readonly ProfileTabDefinition[];
  readonly value: ProfileTab;
  readonly onChange: (value: string) => void;
}) {
  const { t } = useTranslation();
  if (selector === 'select') {
    return (
      <Select value={value} onValueChange={onChange}>
        <SelectTrigger className="w-full" aria-label={t('player.tabs.label')}>
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          {tabs.map((tab) => (
            <SelectItem key={tab.value} value={tab.value}>{t(tab.labelKey)}</SelectItem>
          ))}
        </SelectContent>
      </Select>
    );
  }
  return (
    <TabsList className="grid w-full auto-cols-fr grid-flow-col gap-0">
      {tabs.map((tab) => (
        <TabsTrigger key={tab.value} value={tab.value} className="px-2 text-xs">
          {t(tab.labelKey)}
        </TabsTrigger>
      ))}
    </TabsList>
  );
}

function ProfileTabContent({ value, keepMounted = false, children }: { readonly value: ProfileTab; readonly keepMounted?: boolean; readonly children: ReactNode }) {
  return (
    <TabsContent value={value} forceMount={keepMounted ? true : undefined} className="mt-4 space-y-3 data-[state=inactive]:hidden">
      {children}
    </TabsContent>
  );
}

export function PlayerProfileTabs({ state, profile, tabSelector, focus = null, onOpenPlayer }: PlayerProfileTabsProps) {
  const [selectedTab, setSelectedTab] = useState<ProfileTab | null>(null);
  const [shownFocus, setShownFocus] = useState<PunishmentFocus | null>(null);
  if (focus !== shownFocus) {
    setShownFocus(focus);
    if (focus !== null) setSelectedTab('history');
  }
  const { playerId, access } = state;
  const tabs = visibleProfileTabs(access);
  const activeTab = profileTabOf(selectedTab, tabs);
  const selectTab = (value: string) => setSelectedTab(profileTabOf(value, tabs));

  return (
    <Tabs value={activeTab} className="w-full" onValueChange={selectTab}>
      <TabSelector selector={tabSelector} tabs={tabs} value={activeTab} onChange={selectTab} />
      {access.punish && (
        <ProfileTabContent value="punishment" keepMounted>
          <PlayerPunishTab
            playerId={playerId}
            profile={profile}
            tickets={state.tickets}
            ticketsLoad={state.ticketsLoad}
            punishmentTypes={state.punishmentTypes}
            permittedTypesByCategory={state.permittedTypesByCategory}
          />
        </ProfileTabContent>
      )}
      <ProfileTabContent value="history" keepMounted>
        <PunishmentHistoryTab
          playerId={playerId}
          history={profile.history}
          later={state.laterPunishments}
          tickets={state.tickets}
          ticketsLoad={state.ticketsLoad}
          now={state.now}
          focus={focus}
          onOpenPlayer={onOpenPlayer}
        />
      </ProfileTabContent>
      <ProfileTabContent value="notes" keepMounted>
        <PlayerNotesTab playerId={playerId} notes={profile.notes} later={state.laterNotes} />
      </ProfileTabContent>
      {access.tickets && (
        <ProfileTabContent value="tickets" keepMounted>
          <PlayerTicketsTab playerId={playerId} tickets={state.tickets} load={state.ticketsLoad} isLoading={state.isLoadingTickets} now={state.now} />
        </ProfileTabContent>
      )}
      <ProfileTabContent value="replays">
        <PlayerReplaysList playerId={playerId} />
      </ProfileTabContent>
      <ProfileTabContent value="voice">
        <PlayerVoiceTab playerId={playerId} playerName={profile.username} access={access} />
      </ProfileTabContent>
      <ProfileTabContent value="accounts">
        <PlayerAccountsTab state={state} profile={profile} onOpenPlayer={onOpenPlayer} />
      </ProfileTabContent>
    </Tabs>
  );
}
