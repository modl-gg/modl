import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { useUpdateTranscriptionSettings, type TranscriptionSettingsState } from '@/hooks/data/transcription-settings';
import { isConflictError } from '@/lib/http-error';
import { wholeNumberInRange } from '@/lib/whole-number';
import {
  LIVE_TRANSCRIPTION_LIMIT_BOUNDS,
  LIVE_TRANSCRIPTION_LIMIT_FIELDS,
  MAX_PRICE_PER_AUDIO_MINUTE,
  TRANSCRIPTION_LIMIT_BOUNDS,
  TRANSCRIPTION_LIMIT_FIELDS,
  limitsText,
  parsedLimits,
  parsedPrice,
  type LiveTranscriptionLimitField,
  type TranscriptionLimitField,
  type TranscriptionLimitsText,
} from '@/lib/transcription-settings';
import { FIELD_WIDTH, SettingsSection } from '../layout/SettingsSections';
import { useSettingsDraft } from '../save/use-settings-draft';
import { transcriptionErrorMessageKey } from './transcription-messages';

const REPORT_LABELS: Record<TranscriptionLimitField, string> = {
  minutesPerHour: 'settings.transcription.limits.minutesPerHour',
  minutesPerDay: 'settings.transcription.limits.minutesPerDay',
  concurrentJobs: 'settings.transcription.limits.concurrentJobs',
  maxMinutesPerClip: 'settings.transcription.limits.maxMinutesPerClip',
  autoPerReporterPerHour: 'settings.transcription.limits.autoPerReporterPerHour',
  manualPerStaffPerHour: 'settings.transcription.limits.manualPerStaffPerHour',
};

const LIVE_LABELS: Record<LiveTranscriptionLimitField, string> = {
  minutesPerHour: 'settings.transcription.limits.minutesPerHour',
  minutesPerDay: 'settings.transcription.limits.minutesPerDay',
  concurrentJobs: 'settings.transcription.limits.concurrentJobs',
};

type VersionedLimits = Pick<TranscriptionSettingsState, 'limits' | 'liveLimits' | 'pricePerAudioMinute' | 'limitsVersion'>;

function textOf(settings: VersionedLimits): TranscriptionLimitsText {
  return limitsText(settings.limits, settings.liveLimits, settings.pricePerAudioMinute);
}

interface NumberFieldProps {
  label: string;
  value: string;
  error: string | null;
  onChange: (value: string) => void;
}

function NumberField({ label, value, error, onChange }: NumberFieldProps) {
  return (
    <Field label={label} error={error}>
      {(control) => (
        <Input
          {...control}
          inputMode="decimal"
          autoComplete="off"
          maxLength={9}
          value={value}
          className={FIELD_WIDTH.number}
          onChange={(event) => {
            onChange(event.target.value);
          }}
        />
      )}
    </Field>
  );
}

export function TranscriptionLimitsSection({ settings }: { settings: VersionedLimits }) {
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
    <>
      <SettingsSection title={t('settings.transcription.limits.reportTitle')} className="border-t pt-6">
        <div className="grid max-w-xl grid-cols-1 gap-x-6 gap-y-5 sm:grid-cols-2">
          {TRANSCRIPTION_LIMIT_FIELDS.map((field) => (
            <NumberField
              key={field}
              label={t(REPORT_LABELS[field])}
              value={values.report[field]}
              error={wholeNumberInRange(values.report[field], TRANSCRIPTION_LIMIT_BOUNDS[field]) === null
                ? t('settings.ai.limits.range', { ...TRANSCRIPTION_LIMIT_BOUNDS[field] })
                : null}
              onChange={(value) => {
                draft.update((current) => ({ ...current, report: { ...current.report, [field]: value } }));
              }}
            />
          ))}
        </div>
      </SettingsSection>
      <SettingsSection title={t('settings.transcription.limits.liveTitle')}>
        <div className="grid max-w-xl grid-cols-1 gap-x-6 gap-y-5 sm:grid-cols-2">
          {LIVE_TRANSCRIPTION_LIMIT_FIELDS.map((field) => (
            <NumberField
              key={field}
              label={t(LIVE_LABELS[field])}
              value={values.live[field]}
              error={wholeNumberInRange(values.live[field], LIVE_TRANSCRIPTION_LIMIT_BOUNDS[field]) === null
                ? t('settings.ai.limits.range', { ...LIVE_TRANSCRIPTION_LIMIT_BOUNDS[field] })
                : null}
              onChange={(value) => {
                draft.update((current) => ({ ...current, live: { ...current.live, [field]: value } }));
              }}
            />
          ))}
        </div>
      </SettingsSection>
      <SettingsSection title={t('settings.transcription.limits.priceTitle')}>
        <NumberField
          label={t('settings.transcription.limits.pricePerAudioMinute')}
          value={values.price}
          error={parsedPrice(values.price) === undefined
            ? t('settings.transcription.limits.priceRange', { max: MAX_PRICE_PER_AUDIO_MINUTE })
            : null}
          onChange={(price) => {
            draft.update((current) => ({ ...current, price }));
          }}
        />
      </SettingsSection>
    </>
  );
}
