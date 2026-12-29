import type { TFunction } from 'i18next';
import { useTranslation } from 'react-i18next';
import { StatusBadge, type StatusIntent } from '@/components/ui/StatusBadge';
import { punishmentOptionBadges, type PunishmentOptionFlags } from '@/features/punishment/punishment-option-badges';

type LevelTone = 'low' | 'medium' | 'high';

const TONE_INTENTS = {
  low: 'success',
  medium: 'warning',
  high: 'destructive',
} as const satisfies Record<LevelTone, StatusIntent>;

const SEVERITY_LABEL_KEYS: ReadonlyMap<string, string> = new Map([
  ['lenient', 'punishment.severityLenient'],
  ['low', 'punishment.severityLenient'],
  ['regular', 'punishment.severityRegular'],
  ['medium', 'punishment.severityRegular'],
  ['aggravated', 'punishment.severityAggravated'],
  ['severe', 'punishment.severityAggravated'],
  ['high', 'punishment.severityAggravated'],
]);

const OFFENSE_STATUS_LABEL_KEYS: ReadonlyMap<string, string> = new Map([
  ['low', 'punishment.offenseLow'],
  ['first', 'punishment.offenseLow'],
  ['medium', 'punishment.offenseMedium'],
  ['habitual', 'punishment.offenseHabitual'],
]);

const LOW_SEVERITIES: ReadonlySet<string> = new Set(['low', 'lenient']);
const MEDIUM_SEVERITIES: ReadonlySet<string> = new Set(['regular', 'medium']);
const LOW_OFFENSE_STATUSES: ReadonlySet<string> = new Set(['low', 'first']);

function severityTone(severity: string): LevelTone {
  if (LOW_SEVERITIES.has(severity)) return 'low';
  return MEDIUM_SEVERITIES.has(severity) ? 'medium' : 'high';
}

function offenseStatusTone(status: string): LevelTone {
  if (LOW_OFFENSE_STATUSES.has(status)) return 'low';
  return status === 'medium' ? 'medium' : 'high';
}

function labelOf(value: string, labelKeys: ReadonlyMap<string, string>, t: TFunction): string {
  const key = labelKeys.get(value.toLowerCase());
  return key === undefined ? value : t(key);
}

export function severityLabel(severity: string, t: TFunction): string {
  return labelOf(severity, SEVERITY_LABEL_KEYS, t);
}

function LevelBadge({ label, tone }: { label: string; tone: LevelTone }) {
  return <StatusBadge intent={TONE_INTENTS[tone]}>{label}</StatusBadge>;
}

export function SeverityBadge({ severity }: { severity: string }) {
  const { t } = useTranslation();
  return <LevelBadge label={severityLabel(severity, t)} tone={severityTone(severity.toLowerCase())} />;
}

export function OffenseStatusBadge({ status }: { status: string }) {
  const { t } = useTranslation();
  return <LevelBadge label={labelOf(status, OFFENSE_STATUS_LABEL_KEYS, t)} tone={offenseStatusTone(status.toLowerCase())} />;
}

export function PunishmentOptionBadges({ options }: { options: PunishmentOptionFlags }) {
  const { t } = useTranslation();
  return (
    <>
      {punishmentOptionBadges(options).map(({ labelKey, intent }) => (
        <StatusBadge key={labelKey} intent={intent}>{t(labelKey)}</StatusBadge>
      ))}
    </>
  );
}
