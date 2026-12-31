import { useId, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Field, type FieldLayout } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Switch } from '@/components/ui/Switch';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';
import { cn } from '@/lib/utils';
import { FIELD_WIDTH } from './SettingsSections';

interface SwitchRowProps {
  readonly id: string;
  readonly label: string;
  readonly hint?: ReactNode;
  readonly checked: boolean;
  readonly disabled?: boolean;
  readonly onChange: (checked: boolean) => void;
}

export function SwitchRow({ id, label, hint, checked, disabled = false, onChange }: SwitchRowProps) {
  return (
    <div className={cn('flex items-center justify-between gap-4', hint !== undefined && 'min-h-13 py-2')}>
      <div className="min-w-0 space-y-0.5">
        <Label htmlFor={id} className={cn('text-sm', disabled && 'text-muted-foreground')}>{label}</Label>
        {hint !== undefined && <p id={`${id}-hint`} className="text-label text-muted-foreground">{hint}</p>}
      </div>
      <Switch id={id} aria-describedby={hint === undefined ? undefined : `${id}-hint`} checked={checked} disabled={disabled} onCheckedChange={onChange} />
    </div>
  );
}

interface SettingRowProps {
  readonly label: string;
  readonly hint?: ReactNode;
  readonly children: ReactNode;
}

export function SettingRow({ label, hint, children }: SettingRowProps) {
  const labelId = useId();
  return (
    <div role="group" aria-labelledby={labelId} className="flex min-h-13 flex-wrap items-center justify-between gap-x-4 gap-y-2 py-2">
      <div className="min-w-0 space-y-0.5">
        <p id={labelId} className="text-sm font-medium">{label}</p>
        {hint !== undefined && <p className="text-label text-muted-foreground">{hint}</p>}
      </div>
      <div className="flex flex-wrap gap-2">{children}</div>
    </div>
  );
}

export function ValueRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 text-sm">
      <dt className="font-medium">{label}</dt>
      <dd className="min-w-0 text-muted-foreground wrap-anywhere">{children}</dd>
    </div>
  );
}

interface NumberFieldProps {
  readonly label: string;
  readonly unit?: string | undefined;
  readonly hint?: ReactNode;
  readonly range: WholeNumberRange;
  readonly value: string;
  readonly disabled?: boolean;
  readonly layout?: FieldLayout;
  readonly onChange: (value: string) => void;
}

export function NumberField({ label, unit, hint, range, value, disabled = false, layout = 'stacked', onChange }: NumberFieldProps) {
  const { t } = useTranslation();
  const invalid = wholeNumberInRange(value, range) === null;
  const row = layout === 'row';
  return (
    <Field layout={layout} label={label} hint={hint} error={invalid ? t('settings.replays.outOfRange', { min: range.min, max: range.max }) : null}>
      {(control) => (
        <div className={row ? 'relative w-40' : 'flex items-center gap-2'}>
          <Input
            {...control}
            type="number"
            inputMode="numeric"
            min={range.min}
            max={range.max}
            step={1}
            value={value}
            disabled={disabled}
            className={row ? cn('no-spinner', unit !== undefined && 'pr-20') : FIELD_WIDTH.number}
            onChange={(event) => { onChange(event.target.value); }}
          />
          {unit !== undefined && (
            <span className={cn('text-sm text-muted-foreground', row && 'pointer-events-none absolute inset-y-0 right-3 flex items-center')}>{unit}</span>
          )}
        </div>
      )}
    </Field>
  );
}
