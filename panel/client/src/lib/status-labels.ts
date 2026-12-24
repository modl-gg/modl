import type { TFunction } from 'i18next';

export const STATUS_SECTION_IDS = ['instance', 'network', 'database', 'storage', 'backups', 'email', 'ai', 'transcription', 'voice', 'updates'] as const;

export const STATUS_ITEM_KEYS = [
  'instance.version',
  'instance.deployment',
  'instance.java',
  'instance.os',
  'instance.uptime',
  'instance.setup',
  'network.panelUrl',
  'network.port',
  'network.proxyHeaders',
  'network.reachability',
  'network.tunnel',
  'database.type',
  'storage.backend',
  'storage.used',
  'storage.transfer',
  'storage.diskFree',
  'storage.voiceClips',
  'backups.latest',
  'backups.count',
  'backups.schedule',
  'email.delivery',
  'ai.punishmentTypes',
  'transcription.provider',
  'transcription.budget',
  'transcription.queue',
  'transcription.coverage',
  'voice.plugins',
  'voice.evidence',
  'voice.live',
  'updates.checks',
  'updates.available',
  'updates.lastFailure',
] as const;

const KNOWN_SECTIONS: ReadonlySet<string> = new Set(STATUS_SECTION_IDS);
const KNOWN_ITEMS: ReadonlySet<string> = new Set(STATUS_ITEM_KEYS);

export function statusSectionTitleKey(section: string): string | undefined {
  return KNOWN_SECTIONS.has(section) ? `settings.status.section.${section}` : undefined;
}

export function statusItemLabelKey(itemKey: string): string | undefined {
  return KNOWN_ITEMS.has(itemKey) ? `settings.status.item.${itemKey}` : undefined;
}

export function statusSectionTitle(section: string, t: TFunction): string {
  const key = statusSectionTitleKey(section);
  return key === undefined ? section : t(key);
}

export function statusItemLabel(entry: { readonly key: string; readonly label: string }, t: TFunction): string {
  const key = statusItemLabelKey(entry.key);
  return key === undefined ? entry.label : t(key);
}
