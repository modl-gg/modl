import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { useUpdateTranscriptionSettings, type TranscriptionSettingsState } from '@/features/settings/moderation/transcription/use-transcription-settings';
import { isConflictError } from '@/api/http-error';
import {
  LIVE_TRANSCRIPTION_LIMIT_BOUNDS,
  MAX_PRICE_PER_AUDIO_MINUTE,
  REPORT_ONLY_LIMIT_FIELDS,
  SHARED_LIMIT_FIELDS,
  TRANSCRIPTION_LIMIT_BOUNDS,
  limitsText,
  parsedLimits,
  parsedPrice,
  type TranscriptionLimitField,
  type TranscriptionLimitsText,
} from '@/features/settings/moderation/transcription/transcription-settings';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { NumberCell } from '../../layout/NumberCell';
import { NumberField } from '../../layout/SettingFields';
import { SettingsTable } from '../../layout/SettingsTable';
import { PriceField } from '../PriceField';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { transcriptionErrorMessageKey } from './transcription-messages';

const LIMIT_LABELS: Record<TranscriptionLimitField, string> = {
  minutesPerHour: 'settings.transcription.limits.minutesPerHour',
  minutesPerDay: 'settings.transcription.limits.minutesPerDay',
  concurrentJobs: 'settings.transcription.limits.concurrentJobs',
  maxMinutesPerClip: 'settings.transcription.limits.maxMinutesPerClip',
  autoPerReporterPerHour: 'settings.transcription.limits.autoPerReporterPerHour',
  manualPerStaffPerHour: 'settings.transcription.limits.manualPerStaffPerHour',
};

const LIMIT_GROUPS = [
  { id: 'report', label: 'settings.transcription.limits.reports', bounds: TRANSCRIPTION_LIMIT_BOUNDS },
  { id: 'live', label: 'settings.transcription.limits.live', bounds: LIVE_TRANSCRIPTION_LIMIT_BOUNDS },
] as const;

type VersionedLimits = Pick<TranscriptionSettingsState, 'limits' | 'liveLimits' | 'pricePerAudioMinute' | 'limitsVersion'>;

function textOf(settings: VersionedLimits): TranscriptionLimitsText {
  return limitsText(settings.limits, settings.liveLimits, settings.pricePerAudioMinute);
}

interface SharedLimitsTableProps {
  values: TranscriptionLimitsText;
  onChange: (update: (values: TranscriptionLimitsText) => TranscriptionLimitsText) => void;
}

function SharedLimitsTable({ values, onChange }: SharedLimitsTableProps) {
  const { t, i18n } = useTranslation();
  const tableId = useId();
  const numbers = new Intl.NumberFormat(i18n.language);
  return (
    <SettingsTable
      className="max-sm:table-auto"
      head={(
        <>
          <td />
          {LIMIT_GROUPS.map(({ id, label }) => <th key={id} id={`${tableId}-${id}`} scope="col">{t(label)}</th>)}
        </>
      )}
    >
      {SHARED_LIMIT_FIELDS.map((field) => (
        <tr key={field}>
          <th id={`${tableId}-${field}`} scope="row" className="pr-6 text-left font-medium">{t(LIMIT_LABELS[field])}</th>
          {LIMIT_GROUPS.map(({ id, bounds }) => (
            <td key={id} className="whitespace-nowrap">
              <NumberCell
                labelledBy={`${tableId}-${field} ${tableId}-${id}`}
                text={numbers.format(Number(values[id][field]))}
                range={bounds[field]}
                value={Number(values[id][field])}
                disabled={false}
                onChange={(value) => { onChange((current) => ({ ...current, [id]: { ...current[id], [field]: String(value) } })); }}
              />
            </td>
          ))}
        </tr>
      ))}
    </SettingsTable>
  );
}

export function TranscriptionLimitsFields({ settings }: { settings: VersionedLimits }) {
  const { t } = useTranslation();
  const update = useUpdateTranscriptionSettings();
  const draft = useSettingsDraft({
    snapshot: settings,
    fallback: textOf(settings),
    valueOf: textOf,
    isValid: (values) => parsedLimits(values) !== null,
    save: async (values, base): Promise<VersionedLimits | null> => {
      const parsed = parsedLimits(values);
      if (parsed === null) return null;
      return update.mutateAsync({ limitsWrite: { expectedVersion: base.limitsVersion, ...parsed } });
    },
    describeRejection: (error) => (isConflictError(error)
      ? null
      : t(transcriptionErrorMessageKey(error, 'settings.transcription.limits.saveFailed'))),
  });
  const values = draft.value;

  return (
    <AdvancedSettings>
      <SharedLimitsTable values={values} onChange={draft.update} />
      {REPORT_ONLY_LIMIT_FIELDS.map((field) => (
        <NumberField
          key={field}
          layout="row"
          label={t(LIMIT_LABELS[field])}
          value={values.report[field]}
          range={TRANSCRIPTION_LIMIT_BOUNDS[field]}
          onChange={(value) => { draft.update((current) => ({ ...current, report: { ...current.report, [field]: value } })); }}
        />
      ))}
      <PriceField
        layout="row"
        label={t('settings.transcription.limits.pricePerAudioMinute')}
        value={values.price}
        max={MAX_PRICE_PER_AUDIO_MINUTE}
        invalid={parsedPrice(values.price) === undefined}
        onChange={(price) => { draft.update((current) => ({ ...current, price })); }}
      />
    </AdvancedSettings>
  );
}
