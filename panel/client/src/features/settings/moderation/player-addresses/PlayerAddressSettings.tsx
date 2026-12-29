import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import {
  usePlayerAddressSettings,
  useUpdatePlayerAddressSettings,
  type PlayerAddressSettings as PlayerAddressSettingsData,
} from '@/features/settings/moderation/player-addresses/player-addresses';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';
import { ForwardingNoticeBanner } from './ForwardingNoticeBanner';
import { LookupChoice } from './LookupChoice';
import { usePlayerAddressFailureMessage } from './use-player-address-failure';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { useSettingsDraft } from '../../save/use-settings-draft';

function limitRangeOf(settings: PlayerAddressSettingsData): WholeNumberRange {
  return { min: settings.minSharedAccountLimit, max: settings.maxSharedAccountLimit };
}

function limitTextOf(settings: PlayerAddressSettingsData): string {
  return String(settings.sharedAccountLimit);
}

function SharedAccountLimitField({ settings }: { settings: PlayerAddressSettingsData }) {
  const { t } = useTranslation();
  const update = useUpdatePlayerAddressSettings();
  const describeFailure = usePlayerAddressFailureMessage();
  const range = limitRangeOf(settings);
  const draft = useSettingsDraft({
    snapshot: settings,
    fallback: limitTextOf(settings),
    valueOf: limitTextOf,
    isValid: (value) => wholeNumberInRange(value, range) !== null,
    describeRejection: describeFailure,
    save: async (value, base) => {
      const sharedAccountLimit = wholeNumberInRange(value, limitRangeOf(base));
      return sharedAccountLimit === null ? null : update.mutateAsync({ sharedAccountLimit });
    },
  });
  const invalid = !draft.isValid;

  return (
    <Field
      label={t('settings.playerAddresses.sharedLimitLabel')}
      error={invalid ? t('settings.playerAddresses.sharedLimitInvalid', { min: range.min, max: range.max }) : null}
    >
      {(control) => (
        <div className="flex items-center gap-2">
          <Input
            {...control}
            type="number"
            inputMode="numeric"
            min={range.min}
            max={range.max}
            step={1}
            value={draft.value}
            className={FIELD_WIDTH.number}
            onChange={(event) => { draft.update(event.target.value); }}
          />
          <span className="text-sm text-muted-foreground">{t('settings.playerAddresses.accounts')}</span>
        </div>
      )}
    </Field>
  );
}

const PlayerAddressSettings = () => {
  const { t } = useTranslation();
  const settings = usePlayerAddressSettings(true);

  const { data } = settings;
  if (data === undefined) {
    return <SettingsLoadPlaceholder loads={[settings]} failureMessage={t('settings.playerAddresses.loadFailed')} />;
  }

  return (
    <SettingsSections>
      <SettingsSection>
        <ForwardingNoticeBanner notice={data.forwardingNotice} />
        <LookupChoice settings={data} />
      </SettingsSection>
      <SettingsSection>
        <SharedAccountLimitField settings={data} />
      </SettingsSection>
    </SettingsSections>
  );
};

export default PlayerAddressSettings;
