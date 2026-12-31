import type { TFunction } from 'i18next';
import { platformLabel } from '@/features/update/platform-labels';
import type { ServerUpdate } from '@/features/update/server-updates';

export function serverDetails(server: ServerUpdate, t: TFunction): string {
  const platform = server.platform === '' ? '' : platformLabel(server.platform, t);
  return [platform === serverLabel(server, t) ? '' : platform, server.pluginVersion].filter((detail) => detail !== '').join(' · ');
}

export function serverLabel({ name, platform }: ServerUpdate, t: TFunction): string {
  if (name !== '') return name;
  return platform === '' ? t('settings.servers.unnamed') : platformLabel(platform, t);
}
