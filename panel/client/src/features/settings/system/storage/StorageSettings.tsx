import type { UseQueryResult } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import {
  useOperatorLimits,
  useStorageSettings,
  type StorageSettings as StorageSettingsData,
  type VersionedLimits,
} from '@/features/settings/system/operations';
import { canViewDataRetention } from '@/features/settings/settings-access';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { SettingsTabs } from '../../layout/SettingsTabs';
import { BACKUP_LIMITS, DatabaseTab } from './DatabaseTab';
import { RETENTION_LIMITS, RetentionTab } from './RetentionTab';
import { UPLOAD_LIMITS, UploadsTab } from './UploadsTab';
import { useLimitsDraft } from './use-limits-draft';

interface StorageTabsProps {
  settings: StorageSettingsData;
  limitsLoad: UseQueryResult<VersionedLimits>;
}

function StorageTabs({ settings, limitsLoad }: StorageTabsProps) {
  const { t } = useTranslation();
  const { isSuperAdmin, settingsAccess } = usePermissions();
  const limits = useLimitsDraft(settings, limitsLoad.data);

  const uploads = {
    id: 'uploads',
    label: t('settings.storage.tabs.uploads'),
    invalid: limits.hasInvalid(UPLOAD_LIMITS),
    content: <UploadsTab settings={settings} limits={limits} />,
  };
  const database = {
    id: 'database',
    label: t('settings.storage.tabs.database'),
    invalid: limits.hasInvalid(BACKUP_LIMITS),
    content: <DatabaseTab limits={limits} />,
  };
  const retention = {
    id: 'retention',
    label: t('settings.storage.tabs.retention'),
    invalid: limits.hasInvalid(RETENTION_LIMITS),
    content: <RetentionTab limits={limits} limitsLoad={limitsLoad} />,
  };

  return <SettingsTabs tabs={[uploads, ...(isSuperAdmin ? [database] : []), ...(canViewDataRetention(settingsAccess) ? [retention] : [])]} />;
}

export default function StorageSettings() {
  const { t } = useTranslation();
  const { isSuperAdmin, settingsAccess } = usePermissions();
  const settings = useStorageSettings();
  const limitsLoad = useOperatorLimits({ enabled: canViewDataRetention(settingsAccess) });
  const loads = isSuperAdmin ? [settings, limitsLoad] : [settings];

  if (settings.data === undefined || !isSettingsLoadReady(loads)) {
    return <SettingsLoadPlaceholder loads={loads} failureMessage={t('settings.storage.loadFailed')} />;
  }
  return <StorageTabs settings={settings.data} limitsLoad={limitsLoad} />;
}
