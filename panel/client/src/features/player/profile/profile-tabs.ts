import type { PlayerProfileAccess } from '@/app/session/permissions.ts';

export const PROFILE_TABS = [
  { value: 'history', labelKey: 'player.tabs.history' },
  { value: 'linked', labelKey: 'player.tabs.linked' },
  { value: 'notes', labelKey: 'player.tabs.notes' },
  { value: 'tickets', labelKey: 'player.tabs.tickets' },
  { value: 'replays', labelKey: 'player.tabs.replays' },
  { value: 'names', labelKey: 'player.tabs.names' },
  { value: 'addresses', labelKey: 'player.tabs.addresses' },
  { value: 'voicelogs', labelKey: 'player.tabs.voiceLogs' },
  { value: 'voice', labelKey: 'player.tabs.voice' },
  { value: 'punishment', labelKey: 'player.tabs.punish' },
] as const;

export type ProfileTabDefinition = (typeof PROFILE_TABS)[number];
export type ProfileTab = ProfileTabDefinition['value'];

export const DEFAULT_PROFILE_TAB: ProfileTab = 'history';

function isAccessible(tab: ProfileTab, access: PlayerProfileAccess): boolean {
  switch (tab) {
    case 'tickets':
      return access.tickets;
    case 'punishment':
      return access.punish;
    case 'voice':
      return access.voiceData;
    case 'voicelogs':
      return access.voiceLogs;
    case 'history':
    case 'linked':
    case 'notes':
    case 'replays':
    case 'names':
    case 'addresses':
      return true;
  }
}

export function visibleProfileTabs(access: PlayerProfileAccess): readonly ProfileTabDefinition[] {
  return PROFILE_TABS.filter((tab) => isAccessible(tab.value, access));
}

export function profileTabOf(value: string, tabs: readonly ProfileTabDefinition[]): ProfileTab {
  return tabs.find((tab) => tab.value === value)?.value ?? DEFAULT_PROFILE_TAB;
}
