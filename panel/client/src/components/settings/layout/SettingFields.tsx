import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';
import { cn } from '@/lib/utils';
import { FIELD_WIDTH } from './SettingsSections';

interface SwitchRowProps {
  readonly id: string;
  readonly label: string;
  readonly checked: boolean;
  readonly disabled?: boolean;
  readonly onChange: (checked: boolean) => void;
}

export function SwitchRow({ id, label, checked, disabled = false, onChange }: SwitchRowProps) {
  return (
    <div className="flex items-center justify-between gap-4">
      <Label htmlFor={id} className={cn(disabled && 'text-muted-foreground')}>{label}</Label>
      <Switch id={id} checked={checked} disabled={disabled} onCheckedChange={onChange} />
    </div>
  );
}

interface NumberFieldProps {
  readonly label: string;
  readonly unit?: string | undefined;
  readonly range: WholeNumberRange;
  readonly value: string;
  readonly disabled?: boolean;
  readonly onChange: (value: string) => void;
}

export function NumberField({ label, unit, range, value, disabled = false, onChange }: NumberFieldProps) {
  const { t } = useTranslation();
  const invalid = wholeNumberInRange(value, range) === null;
  return (
    <Field label={label} error={invalid ? t('settings.replays.outOfRange', { min: range.min, max: range.max }) : null}>
      {(control) => (
        <div className="flex items-center gap-2">
          <Input
            {...control}
            type="number"
            inputMode="numeric"
            min={range.min}
            max={range.max}
            step={1}
            value={value}
            disabled={disabled}
            className={FIELD_WIDTH.number}
            onChange={(event) => { onChange(event.target.value); }}
          />
          {unit !== undefined && <span className="text-sm text-muted-foreground">{unit}</span>}
        </div>
      )}
    </Field>
  );
}
