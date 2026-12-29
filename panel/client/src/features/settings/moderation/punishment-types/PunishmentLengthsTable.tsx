import { useId, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Input } from '@/components/ui/Input';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import {
  DURATION_UNITS,
  OFFENSE_LEVELS,
  actionOfKind,
  type DurationSetting,
  type DurationUnit,
  type OffenseLevel,
} from '@/features/punishment/punishment-durations';
import { useOutsideInteraction } from '@/lib/browser/use-outside-interaction';
import { cn } from '@/lib/utils';
import type { WholeNumberRange } from '@/lib/whole-number';
import {
  lengthAt,
  lengthColumnsOf,
  lengthUnitOf,
  pointsAt,
  withLengthAction,
  withLengthAt,
  withLengthUnit,
  withPointsAt,
  type LengthColumn,
  type LengthUnit,
} from './punishment-type-lengths';
import { DURATION_VALUE_RANGE, PUNISHMENT_POINTS_RANGE, hasEnforceableLength, isPermanentDuration, wholeNumberInputValue } from './punishment-type-limits';
import type { PunishmentTypeConfig } from './punishment-types';

const COLUMN_LABEL_KEYS: Record<LengthColumn, string> = {
  every: 'settings.page.length',
  low: 'settings.page.lowSeverity',
  regular: 'settings.page.regularSeverity',
  severe: 'settings.page.severeSeverity',
};

const LEVEL_LABEL_KEYS: Record<OffenseLevel, string> = {
  first: 'settings.punishmentTypeDialog.firstOffense',
  medium: 'settings.punishmentTypeDialog.mediumOffense',
  habitual: 'settings.punishmentTypeDialog.habitualOffense',
};

const UNIT_LABEL_KEYS: Record<LengthUnit, string> = {
  seconds: 'punishment.seconds',
  minutes: 'punishment.minutes',
  hours: 'punishment.hours',
  days: 'punishment.days',
  weeks: 'punishment.weeks',
  months: 'punishment.months',
  permanent: 'punishment.permanent',
};

const LENGTH_UNITS: readonly LengthUnit[] = [...DURATION_UNITS, 'permanent'];

const INTL_UNITS: Record<DurationUnit, string> = {
  seconds: 'second',
  minutes: 'minute',
  hours: 'hour',
  days: 'day',
  weeks: 'week',
  months: 'month',
};

const LENGTH_ACTIONS = ['ban', 'mute'] as const;

function useLengthText() {
  const { t, i18n } = useTranslation();
  return (setting: DurationSetting): string => {
    if (setting.type === null || !hasEnforceableLength(setting)) return t('settings.punishmentTypeDialog.lengthNotSet');
    const mutes = actionOfKind(setting.type) === 'mute';
    if (isPermanentDuration(setting)) {
      return t(mutes ? 'settings.punishmentTypeDialog.kindPermanentMute' : 'settings.punishmentTypeDialog.kindPermanentBan');
    }
    const length = new Intl.NumberFormat(i18n.language, { style: 'unit', unit: INTL_UNITS[setting.unit], unitDisplay: 'long' }).format(setting.value);
    return t(mutes ? 'settings.punishmentTypeDialog.lengthMute' : 'settings.punishmentTypeDialog.lengthBan', { length });
  };
}

interface NumberCellInputProps {
  labelledBy: string;
  range: WholeNumberRange;
  value: number;
  invalid?: boolean;
  onChange: (value: number) => void;
}

function NumberCellInput({ labelledBy, range, value, invalid = false, onChange }: NumberCellInputProps) {
  return (
    <Input
      autoFocus
      type="number"
      inputMode="numeric"
      aria-labelledby={labelledBy}
      aria-invalid={invalid}
      min={range.min}
      max={range.max}
      value={value === 0 ? '' : value}
      className="no-spinner w-11 shrink-0 px-2"
      onFocus={(event) => { event.target.select(); }}
      onChange={(event) => {
        const next = wholeNumberInputValue(event.target.value, range);
        if (next !== null) onChange(next);
      }}
    />
  );
}

function CellEditor({ onClose, children }: { onClose: (refocus: boolean) => void; children: ReactNode }) {
  const inside = useOutsideInteraction(() => { onClose(false); });
  const closeOnKey = (event: KeyboardEvent<HTMLDivElement>) => {
    const confirms = event.key === 'Enter' && event.target instanceof HTMLInputElement;
    const leaves = event.key === 'Escape' && event.target instanceof Node && event.currentTarget.contains(event.target);
    if (!confirms && !leaves) return;
    event.preventDefault();
    onClose(true);
  };
  return <div className="flex gap-1 pr-1" onKeyDown={closeOnKey} {...inside}>{children}</div>;
}

interface EditableCellProps {
  labelledBy: string;
  text: string;
  invalid?: boolean;
  children: ReactNode;
}

function EditableCell({ labelledBy, text, invalid = false, children }: EditableCellProps) {
  const buttonId = useId();
  const [editing, setEditing] = useState(false);
  const refocusRef = useRef(false);

  if (editing) {
    return (
      <CellEditor
        onClose={(refocus) => {
          refocusRef.current = refocus;
          setEditing(false);
        }}
      >
        {children}
      </CellEditor>
    );
  }
  return (
    <button
      ref={(button) => {
        if (button === null || !refocusRef.current) return;
        refocusRef.current = false;
        button.focus();
      }}
      id={buttonId}
      type="button"
      aria-labelledby={`${labelledBy} ${buttonId}`}
      className={cn(
        '-ml-3 flex h-10 w-full items-center rounded-md px-3 text-left hover:bg-field focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring',
        invalid && 'text-destructive-text',
      )}
      onClick={() => { setEditing(true); }}
    >
      {text}
    </button>
  );
}

interface LengthCellProps {
  labelledBy: string;
  level: OffenseLevel;
  setting: DurationSetting;
  onChange: (setting: DurationSetting) => void;
}

function LengthCell({ labelledBy, level, setting, onChange }: LengthCellProps) {
  const { t } = useTranslation();
  const lengthText = useLengthText();
  const levelLabel = t(LEVEL_LABEL_KEYS[level]);
  const unit = lengthUnitOf(setting);
  const invalid = !hasEnforceableLength(setting);

  return (
    <EditableCell labelledBy={labelledBy} text={lengthText(setting)} invalid={invalid}>
      {unit !== 'permanent' && (
        <NumberCellInput
          labelledBy={labelledBy}
          range={DURATION_VALUE_RANGE}
          value={setting.value}
          invalid={setting.value === 0}
          onChange={(value) => { onChange({ ...setting, value }); }}
        />
      )}
      <Select
        value={unit}
        onValueChange={(next) => {
          const chosen = LENGTH_UNITS.find((candidate) => candidate === next);
          if (chosen !== undefined) onChange(withLengthUnit(setting, chosen));
        }}
      >
        <SelectTrigger autoFocus={unit === 'permanent'} aria-label={t('settings.punishmentTypeDialog.durationUnitLabel', { level: levelLabel })} className="min-w-0 gap-0.5 px-2">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          {LENGTH_UNITS.map((option) => (
            <SelectItem key={option} value={option}>{t(UNIT_LABEL_KEYS[option])}</SelectItem>
          ))}
        </SelectContent>
      </Select>
      <Select
        value={setting.type === null ? '' : actionOfKind(setting.type)}
        onValueChange={(next) => {
          const chosen = LENGTH_ACTIONS.find((candidate) => candidate === next);
          if (chosen !== undefined) onChange(withLengthAction(setting, chosen));
        }}
      >
        <SelectTrigger
          aria-label={t('settings.punishmentTypeDialog.durationKindLabel', { level: levelLabel })}
          aria-invalid={setting.type === null}
          className="w-auto shrink-0 gap-0.5 px-2"
        >
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectItem value="ban">{t('settings.punishmentTypeDialog.kindBan')}</SelectItem>
          <SelectItem value="mute">{t('settings.punishmentTypeDialog.kindMute')}</SelectItem>
        </SelectContent>
      </Select>
    </EditableCell>
  );
}

interface PunishmentLengthsTableProps {
  type: PunishmentTypeConfig;
  onChange: (update: (type: PunishmentTypeConfig) => PunishmentTypeConfig) => void;
}

export function PunishmentLengthsTable({ type, onChange }: PunishmentLengthsTableProps) {
  const { t } = useTranslation();
  const tableId = useId();
  const columns = lengthColumnsOf(type);
  const columnId = (column: LengthColumn) => `${tableId}-${column}`;
  const levelId = (level: OffenseLevel) => `${tableId}-${level}`;
  const pointsId = `${tableId}-points`;

  return (
    <div className="-mx-3 overflow-x-auto px-3">
      <table className={cn('w-full table-fixed text-sm', columns.length > 1 && 'min-w-3xl max-xl:min-w-4xl')}>
        <thead>
          <tr className="border-b text-left text-label">
            <td className="w-38" />
            {columns.map((column) => (
              <th key={column} id={columnId(column)} scope="col" className="pb-3 font-semibold">{t(COLUMN_LABEL_KEYS[column])}</th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y">
          {OFFENSE_LEVELS.map((level) => (
            <tr key={level} className="h-13">
              <th id={levelId(level)} scope="row" className="text-left font-medium">{t(LEVEL_LABEL_KEYS[level])}</th>
              {columns.map((column) => (
                <td key={column}>
                  <LengthCell
                    labelledBy={`${levelId(level)} ${columnId(column)}`}
                    level={level}
                    setting={lengthAt(type, column, level)}
                    onChange={(setting) => { onChange((current) => withLengthAt(current, column, level, setting)); }}
                  />
                </td>
              ))}
            </tr>
          ))}
          <tr className="h-13">
            <th id={pointsId} scope="row" className="text-left font-medium">{t('settings.punishmentTypeDialog.pointsPlaceholder')}</th>
            {columns.map((column) => (
              <td key={column}>
                <EditableCell labelledBy={`${pointsId} ${columnId(column)}`} text={String(pointsAt(type, column))}>
                  <NumberCellInput
                    labelledBy={`${pointsId} ${columnId(column)}`}
                    range={PUNISHMENT_POINTS_RANGE}
                    value={pointsAt(type, column)}
                    onChange={(points) => { onChange((current) => withPointsAt(current, column, points)); }}
                  />
                </EditableCell>
              </td>
            ))}
          </tr>
        </tbody>
      </table>
    </div>
  );
}
