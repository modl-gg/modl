import { useTranslation } from 'react-i18next';
import { Field, type FieldLayout } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { FIELD_WIDTH } from '../layout/SettingsSections';

const MAX_LENGTH = 14;

interface PriceFieldProps {
  label: string;
  value: string;
  max: number;
  invalid: boolean;
  disabled?: boolean;
  layout?: FieldLayout;
  onChange: (value: string) => void;
}

export function PriceField({ label, value, max, invalid, disabled = false, layout = 'stacked', onChange }: PriceFieldProps) {
  const { t } = useTranslation();
  return (
    <Field layout={layout} label={label} error={invalid ? t('settings.transcription.limits.priceRange', { max }) : null}>
      {(control) => (
        <Input
          {...control}
          inputMode="decimal"
          autoComplete="off"
          maxLength={MAX_LENGTH}
          value={value}
          disabled={disabled}
          className={FIELD_WIDTH.number}
          onChange={(event) => {
            onChange(event.target.value);
          }}
        />
      )}
    </Field>
  );
}
