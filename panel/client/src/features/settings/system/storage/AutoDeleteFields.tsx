import { useTranslation } from 'react-i18next';
import { Notice } from '@/components/ui/Notice';
import type { WholeNumberRange } from '@/lib/whole-number';
import { DaysField } from './DaysField';
import { SwitchRow } from '../../layout/SettingFields';

export interface AutoDeleteDraft {
  enabled: boolean;
  days: string;
}

interface AutoDeleteFieldsProps {
  id: string;
  texts: { readonly label: string; readonly hint: string; readonly offWarning: string };
  value: AutoDeleteDraft;
  range: WholeNumberRange;
  disabled: boolean;
  onChange: (change: Partial<AutoDeleteDraft>) => void;
}

export function AutoDeleteFields({ id, texts, value, range, disabled, onChange }: AutoDeleteFieldsProps) {
  const { t } = useTranslation();
  return (
    <>
      <SwitchRow
        id={id}
        label={texts.label}
        hint={texts.hint}
        checked={value.enabled}
        disabled={disabled}
        onChange={(enabled) => { onChange({ enabled }); }}
      />
      {value.enabled ? (
        <DaysField
          label={t('settings.dataRetention.replaysKeep')}
          value={value.days}
          range={range}
          disabled={disabled}
          onChange={(days) => { onChange({ days }); }}
        />
      ) : (
        <Notice variant="warning">{texts.offWarning}</Notice>
      )}
    </>
  );
}
