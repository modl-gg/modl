import type { TFunction } from 'i18next';
import { platformLabel } from '@/features/update/platform-labels';
import type { ServerUpdate } from '@/features/update/server-updates';

export function serverLabel({ name, platform }: ServerUpdate, t: TFunction): string {
  if (name !== '') return name;
  return platform === '' ? t('settings.servers.unnamed') : platformLabel(platform, t);
}
