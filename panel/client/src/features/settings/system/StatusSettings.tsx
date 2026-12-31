import { Check, Copy } from 'lucide-react';
import { useTranslation } from 'react-i18next';
import { Notice } from '@/components/ui/Notice';
import { useCopyToClipboard } from '@/components/ui/use-copy-to-clipboard';
import { useStatusReport, type StatusLevelId, type StatusReportEntry } from '@/features/settings/system/operations';
import { statusItemLabel, statusSectionTitle } from '@/features/settings/system/status-labels';
import { ValueRow } from '../layout/SettingFields';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { SettingsPageAction, SettingsPageActionButton } from '../layout/SettingsPageFrame';

const NOTICE_VARIANTS = {
  problem: 'error',
  warning: 'warning',
} as const;

const VALUE_CLASSES: Readonly<Record<StatusLevelId, string | undefined>> = {
  ok: undefined,
  warning: 'text-warning',
  problem: 'text-destructive-text',
};

function LeveledValue({ entry }: { entry: StatusReportEntry }) {
  const { t } = useTranslation();
  return (
    <>
      {entry.level !== 'ok' && <span className="sr-only">{`${t(`settings.status.level.${entry.level}`)}: `}</span>}
      {entry.value}
    </>
  );
}

function StatusNotices({ entries, level }: { entries: readonly StatusReportEntry[]; level: keyof typeof NOTICE_VARIANTS }) {
  const { t } = useTranslation();
  return entries.filter((entry) => entry.level === level).map((entry) => (
    <Notice key={entry.key} variant={NOTICE_VARIANTS[level]} title={`${statusSectionTitle(entry.section, t)}: ${statusItemLabel(entry, t)}`}>
      <LeveledValue entry={entry} />
    </Notice>
  ));
}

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
      {data.entries.some((entry) => entry.level !== 'ok') && (
        <div className="space-y-3">
          <StatusNotices entries={data.entries} level="problem" />
          <StatusNotices entries={data.entries} level="warning" />
        </div>
      )}
      {groupBySection(data.entries).map(([section, entries]) => (
        <SettingsSection key={section} title={statusSectionTitle(section, t)}>
          <dl className="space-y-4">
            {entries.map((entry) => (
              <ValueRow key={entry.key} label={statusItemLabel(entry, t)}>
                <span className={VALUE_CLASSES[entry.level]}><LeveledValue entry={entry} /></span>
              </ValueRow>
            ))}
          </dl>
        </SettingsSection>
      ))}
    </SettingsSections>
  );
};

export default StatusSettings;
