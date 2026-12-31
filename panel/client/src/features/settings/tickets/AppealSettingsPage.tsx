import { useTranslation } from 'react-i18next';
import { useAppealSettings, useUpdateAppealSettings } from './appeal-settings';
import { APPEAL_LIMIT_RANGE, appealLimitDraft, appealsPerPunishment, type AppealLimitDraft } from './appeals-per-punishment';
import { NumberField, SwitchRow } from '../layout/SettingFields';
import { useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { SettingsLoadGate, SettingsSection } from '../layout/SettingsSections';
import { useSettingsDraft } from '../save/use-settings-draft';

type AppealSettingsSnapshot = NonNullable<ReturnType<typeof useAppealSettings>['data']>;

interface AppealSettingsDraft extends AppealLimitDraft {
  codeRequired: boolean;
}

const DEFAULTS: AppealSettingsDraft = { codeRequired: true, ...appealLimitDraft(1) };

function draftOf({ data }: AppealSettingsSnapshot): AppealSettingsDraft {
  return { codeRequired: data.codeRequired, ...appealLimitDraft(data.appealsPerPunishment) };
}

const AppealSettingsPage = () => {
  const { t } = useTranslation();
  const disabled = !useSettingsPageCanModify();
  const settings = useAppealSettings();
  const update = useUpdateAppealSettings();
  const draft = useSettingsDraft({
    snapshot: settings.data ?? undefined,
    fallback: DEFAULTS,
    valueOf: draftOf,
    isValid: (value) => appealsPerPunishment(value) !== null,
    save: async (value, base) => {
      const limit = appealsPerPunishment(value);
      if (limit === null) return null;
      return update.mutateAsync({ expectedVersion: base._meta.version, codeRequired: value.codeRequired, appealsPerPunishment: limit });
    },
  });
  const { codeRequired, unlimited, limit } = draft.value;
  const change = (patch: Partial<AppealSettingsDraft>) => {
    draft.update((current) => ({ ...current, ...patch }));
  };

  return (
    <SettingsLoadGate loads={[settings]}>
      <SettingsSection>
        <SwitchRow
          id="appeal-code-required"
          label={t('settings.appeals.codeRequired')}
          hint={t('settings.appeals.codeRequiredHint')}
          checked={codeRequired}
          disabled={disabled}
          onChange={(checked) => { change({ codeRequired: checked }); }}
        />
        <SwitchRow
          id="appeals-unlimited"
          label={t('settings.appeals.unlimited')}
          checked={unlimited}
          disabled={disabled}
          onChange={(checked) => { change({ unlimited: checked }); }}
        />
        {!unlimited && (
          <NumberField
            layout="row"
            label={t('settings.appeals.perPunishment')}
            range={APPEAL_LIMIT_RANGE}
            value={limit}
            disabled={disabled}
            onChange={(value) => { change({ limit: value }); }}
          />
        )}
      </SettingsSection>
    </SettingsLoadGate>
  );
};

export default AppealSettingsPage;
