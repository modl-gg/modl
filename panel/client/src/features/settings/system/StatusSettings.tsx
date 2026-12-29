import { Check, Copy } from 'lucide-react';
import { useTranslation } from 'react-i18next';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { useCopyToClipboard } from '@/components/ui/use-copy-to-clipboard';
import { useStatusReport, type StatusLevelId, type StatusReportEntry } from '@/features/settings/system/operations';
import { statusItemLabel, statusSectionTitle } from '@/features/settings/system/status-labels';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { SettingsPageAction, SettingsPageActionButton } from '../layout/SettingsPageFrame';

const LEVEL_INTENTS = {
  ok: 'success',
  warning: 'warning',
  problem: 'destructive',
} as const satisfies Record<StatusLevelId, 'success' | 'warning' | 'destructive'>;

function groupBySection(entries: readonly StatusReportEntry[]): [string, StatusReportEntry[]][] {
  const sections = new Map<string, StatusReportEntry[]>();
  for (const entry of entries) {
    sections.set(entry.section, [...(sections.get(entry.section) ?? []), entry]);
  }
  return [...sections.entries()];
}

const StatusSettings = () => {
  const { t } = useTranslation();
  const status = useStatusReport();
  const { data } = status;
  const { copy, copiedValue } = useCopyToClipboard(t('settings.status.copyFailed'));

  if (data === undefined) return <SettingsLoadPlaceholder loads={[status]} failureMessage={t('settings.status.loadFailed')} />;

  return (
    <SettingsSections>
      <SettingsPageAction>
        <SettingsPageActionButton
          icon={copiedValue === data.report ? Check : Copy}
          label={copiedValue === data.report ? t('common.copied') : t('settings.status.copyReport')}
          onClick={(event) => { void copy(data.report, event.currentTarget); }}
        />
      </SettingsPageAction>
      {groupBySection(data.entries).map(([section, entries]) => (
        <SettingsSection key={section} title={statusSectionTitle(section, t)}>
          <dl className="divide-y rounded-md border">
            {entries.map((entry) => (
              <div key={entry.key} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                <dt className="text-sm text-muted-foreground">{statusItemLabel(entry, t)}</dt>
                <dd className="flex items-center gap-2 text-sm break-all">
                  {entry.value}
                  {entry.level !== 'ok' && (
                    <StatusBadge intent={LEVEL_INTENTS[entry.level]}>{t(`settings.status.level.${entry.level}`)}</StatusBadge>
                  )}
                </dd>
              </div>
            ))}
          </dl>
        </SettingsSection>
      ))}
    </SettingsSections>
  );
};

export default StatusSettings;
