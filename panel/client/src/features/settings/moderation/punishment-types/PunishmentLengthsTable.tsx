import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { EditableCell, NumberCellInput } from '@/components/ui/EditableCell';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import {
  DURATION_UNITS,
  OFFENSE_LEVELS,
  actionOfKind,
  type DurationSetting,
  type DurationUnit,
  type OffenseLevel,
} from '@/features/punishment/punishment-durations';
import type { WholeNumberRange } from '@/lib/whole-number';
import { SettingsTable } from '../../layout/SettingsTable';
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

interface LengthNumberInputProps {
  labelledBy: string;
  range: WholeNumberRange;
  value: number;
  invalid?: boolean;
  onChange: (value: number) => void;
}

function LengthNumberInput({ range, value, onChange, ...cell }: LengthNumberInputProps) {
  return (
    <NumberCellInput
      {...cell}
      range={range}
      value={value === 0 ? '' : String(value)}
      onChange={(text) => {
        const next = wholeNumberInputValue(text, range);
        if (next !== null) onChange(next);
      }}
    />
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
        <LengthNumberInput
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
    <SettingsTable
      className={columns.length > 1 ? 'min-w-3xl max-xl:min-w-4xl' : undefined}
      head={(
        <>
          <td className="w-38" />
          {columns.map((column) => (
            <th key={column} id={columnId(column)} scope="col">{t(COLUMN_LABEL_KEYS[column])}</th>
          ))}
        </>
      )}
    >
      {OFFENSE_LEVELS.map((level) => (
        <tr key={level}>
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
      <tr>
        <th id={pointsId} scope="row" className="text-left font-medium">{t('settings.punishmentTypeDialog.pointsPlaceholder')}</th>
        {columns.map((column) => (
          <td key={column}>
            <EditableCell labelledBy={`${pointsId} ${columnId(column)}`} text={String(pointsAt(type, column))}>
              <LengthNumberInput
                labelledBy={`${pointsId} ${columnId(column)}`}
                range={PUNISHMENT_POINTS_RANGE}
                value={pointsAt(type, column)}
                onChange={(points) => { onChange((current) => withPointsAt(current, column, points)); }}
              />
            </EditableCell>
          </td>
        ))}
      </tr>
    </SettingsTable>
  );
}
