import type { TFunction } from 'i18next';
import { platformLabel } from '@/lib/platform-labels';
import type { ServerUpdate } from '@/lib/server-updates';

export function serverLabel({ name, platform }: ServerUpdate, t: TFunction): string {
  if (name !== '') return name;
  return platform === '' ? t('settings.servers.unnamed') : platformLabel(platform, t);
}

export function serverContentKey({ name, platform, pluginVersion }: ServerUpdate): string {
  return `${name}/${platform}/${pluginVersion}`;
}
