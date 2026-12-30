import type { PlayerProfileAccess } from '@/app/session/permissions.ts';

export const PROFILE_TABS = [
  { value: 'punishment', labelKey: 'player.tabs.punish' },
  { value: 'history', labelKey: 'player.tabs.history' },
  { value: 'notes', labelKey: 'player.tabs.notes' },
  { value: 'tickets', labelKey: 'player.tabs.tickets' },
  { value: 'replays', labelKey: 'player.tabs.replays' },
  { value: 'voice', labelKey: 'player.tabs.voice' },
  { value: 'accounts', labelKey: 'player.tabs.accounts' },
] as const;

export type ProfileTabDefinition = (typeof PROFILE_TABS)[number];
export type ProfileTab = ProfileTabDefinition['value'];

function isAccessible(tab: ProfileTab, access: PlayerProfileAccess): boolean {
  switch (tab) {
    case 'tickets':
      return access.tickets;
    case 'punishment':
      return access.punish;
    case 'voice':
      return access.voiceData || access.voiceLogs || access.voiceWatch;
    case 'history':
    case 'notes':
    case 'replays':
    case 'accounts':
      return true;
  }
}

export function visibleProfileTabs(access: PlayerProfileAccess): readonly ProfileTabDefinition[] {
  return PROFILE_TABS.filter((tab) => isAccessible(tab.value, access));
}

export function profileTabOf(value: string | null, tabs: readonly ProfileTabDefinition[]): ProfileTab {
  return (tabs.find((tab) => tab.value === value) ?? tabs[0])?.value ?? 'history';
}
