import type { ReactNode } from 'react';
import { Field } from '@/components/ui/Field';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { Textarea } from '@/components/ui/Textarea';
import { wholeNumberOf, type WholeNumberRange } from '@/lib/whole-number';
import { NumberField } from '../../layout/SettingFields';
import { FIELD_WIDTH } from '../../layout/SettingsSections';
import { linesOf } from './live-draft';

interface LiveNumberProps {
  label: string;
  unit?: string | undefined;
  value: number;
  range: WholeNumberRange;
  disabled: boolean;
  onChange: (value: number) => void;
}

export function LiveNumber({ value, onChange, ...row }: LiveNumberProps) {
  return <NumberField {...row} layout="row" value={Number.isNaN(value) ? '' : String(value)} onChange={(text) => { onChange(wholeNumberOf(text)); }} />;
}

export interface LiveChoice<T extends string> {
  value: T;
  label: string;
  unavailable?: boolean;
}

interface LiveChoicesProps<T extends string> {
  value: T;
  choices: readonly LiveChoice<T>[];
  disabled?: boolean;
  onChange: (value: T) => void;
}

export function LiveChoices<T extends string>({ value, choices, disabled = false, onChange, children }: LiveChoicesProps<T> & { children: ReactNode }) {
  return (
    <Select
      value={value}
      disabled={disabled}
      onValueChange={(chosen) => {
        const next = choices.find((choice) => choice.value === chosen);
        if (next !== undefined) onChange(next.value);
      }}
    >
      {children}
      <SelectContent>
        {choices.map((choice) => (
          <SelectItem key={choice.value} value={choice.value} disabled={choice.unavailable === true}>{choice.label}</SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

export function LiveSelect<T extends string>({ label, hint, ...choices }: LiveChoicesProps<T> & { label: string; hint?: ReactNode }) {
  return (
    <Field label={label} hint={hint}>
      {(control) => (
        <LiveChoices {...choices}>
          <SelectTrigger {...control} className={FIELD_WIDTH.short}>
            <SelectValue />
          </SelectTrigger>
        </LiveChoices>
      )}
    </Field>
  );
}

interface LiveLinesProps {
  label: string;
  lines: readonly string[];
  error: string | null;
  onChange: (lines: string[]) => void;
}

export function LiveLines({ label, lines, error, onChange }: LiveLinesProps) {
  return (
    <Field label={label} error={error}>
      {(control) => (
        <Textarea
          {...control}
          rows={6}
          value={lines.join('\n')}
          spellCheck={false}
          className="font-mono text-xs"
          onChange={(event) => { onChange(linesOf(event.target.value)); }}
        />
      )}
    </Field>
  );
}
