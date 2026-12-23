import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { FIELD_WIDTH } from '../layout/SettingsSections';
import { inRange, linesOf, wholeNumberOf, type LiveRange } from './live-draft';

interface LiveSwitchProps {
  id: string;
  label: string;
  checked: boolean;
  disabled: boolean;
  onChange: (checked: boolean) => void;
}

export function LiveSwitch({ id, label, checked, disabled, onChange }: LiveSwitchProps) {
  return (
    <div className="flex items-center justify-between gap-4">
      <Label htmlFor={id}>{label}</Label>
      <Switch id={id} checked={checked} disabled={disabled} onCheckedChange={onChange} />
    </div>
  );
}

interface LiveNumberProps {
  label: string;
  unit?: string | undefined;
  value: number;
  range: LiveRange;
  disabled: boolean;
  onChange: (value: number) => void;
}

export function LiveNumber({ label, unit, value, range, disabled, onChange }: LiveNumberProps) {
  const { t } = useTranslation();
  const invalid = !inRange(value, range);
  return (
    <Field label={label} error={invalid ? t('settings.live.outOfRange', { min: range.min, max: range.max }) : null}>
      {(control) => (
        <div className="flex items-center gap-2">
          <Input
            {...control}
            type="number"
            inputMode="numeric"
            min={range.min}
            max={range.max}
            step={1}
            value={Number.isNaN(value) ? '' : String(value)}
            disabled={disabled}
            className={FIELD_WIDTH.number}
            onChange={(event) => { onChange(wholeNumberOf(event.target.value)); }}
          />
          {unit !== undefined && <span className="text-sm text-muted-foreground">{unit}</span>}
        </div>
      )}
    </Field>
  );
}

export interface LiveChoice<T extends string> {
  value: T;
  label: string;
  unavailable?: boolean;
}

interface LiveSelectProps<T extends string> {
  label: string;
  value: T;
  choices: readonly LiveChoice<T>[];
  disabled: boolean;
  onChange: (value: T) => void;
}

export function LiveSelect<T extends string>({ label, value, choices, disabled, onChange }: LiveSelectProps<T>) {
  return (
    <Field label={label}>
      {(control) => (
        <Select
          value={value}
          disabled={disabled}
          onValueChange={(chosen) => {
            const next = choices.find((choice) => choice.value === chosen);
            if (next !== undefined) onChange(next.value);
          }}
        >
          <SelectTrigger {...control} className={FIELD_WIDTH.short}>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {choices.map((choice) => (
              <SelectItem key={choice.value} value={choice.value} disabled={choice.unavailable === true}>{choice.label}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      )}
    </Field>
  );
}

interface LiveLinesProps {
  label: string;
  lines: readonly string[];
  disabled: boolean;
  error?: string | null | undefined;
  onChange: (lines: string[]) => void;
}

export function LiveLines({ label, lines, disabled, error, onChange }: LiveLinesProps) {
  return (
    <Field label={label} error={error ?? null}>
      {(control) => (
        <Textarea
          {...control}
          rows={4}
          value={lines.join('\n')}
          disabled={disabled}
          spellCheck={false}
          className={`${FIELD_WIDTH.text} font-mono text-xs`}
          onChange={(event) => { onChange(linesOf(event.target.value)); }}
        />
      )}
    </Field>
  );
}
