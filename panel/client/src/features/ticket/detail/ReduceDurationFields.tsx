import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { Input } from '@/components/ui/Input';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { durationInputValue, parseDurationInput } from '@/features/punishment/issue/punishment-request';

export type ReduceDurationUnit = 'hours' | 'days' | 'weeks' | 'months';

export interface ReduceDuration {
  value: number;
  unit: ReduceDurationUnit;
}

const UNIT_LABEL_KEYS = {
  hours: 'punishment.hours',
  days: 'punishment.days',
  weeks: 'punishment.weeks',
  months: 'punishment.months',
} as const satisfies Record<ReduceDurationUnit, string>;

const UNITS: readonly ReduceDurationUnit[] = ['hours', 'days', 'weeks', 'months'];

function reduceUnitOf(value: string): ReduceDurationUnit | undefined {
  return UNITS.find((unit) => unit === value);
}

interface ReduceDurationFieldsProps {
  duration: ReduceDuration;
  onChange: (duration: ReduceDuration) => void;
}

export function ReduceDurationFields({ duration, onChange }: ReduceDurationFieldsProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  const valueId = `${fieldId}-value`;
  const unitId = `${fieldId}-unit`;

  return (
    <div className="mb-3 p-3 border rounded-md bg-muted/10">
      <div className="grid grid-cols-2 gap-2">
        <div>
          <label htmlFor={valueId} className="text-xs text-muted-foreground">{t('punishment.duration')}</label>
          <Input
            id={valueId}
            type="number"
            className="mt-1 h-8 py-1"
            value={durationInputValue(duration.value)}
            onChange={(event) => {
              onChange({ ...duration, value: parseDurationInput(event.target.value) });
            }}
            min={1}
          />
        </div>
        <div>
          <label htmlFor={unitId} className="text-xs text-muted-foreground">{t('player.unit')}</label>
          <Select
            value={duration.unit}
            onValueChange={(unit) => {
              onChange({ ...duration, unit: reduceUnitOf(unit) ?? duration.unit });
            }}
          >
            <SelectTrigger id={unitId} className="mt-1 h-8 py-1">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {UNITS.map((unit) => (
                <SelectItem key={unit} value={unit}>{t(UNIT_LABEL_KEYS[unit])}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>
    </div>
  );
}
