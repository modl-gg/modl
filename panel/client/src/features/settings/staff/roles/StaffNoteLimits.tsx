import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { NumberCell } from '../../layout/NumberCell';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsTable } from '../../layout/SettingsTable';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { STAFF_NOTE_RANGES, useUpdateStaffNoteSettings, type StaffNoteSettings, type useStaffNoteSettings } from './staff-note-settings';

type StaffNoteSettingsSnapshot = NonNullable<ReturnType<typeof useStaffNoteSettings>['data']>;

const LIMITS: readonly { readonly id: keyof StaffNoteSettings; readonly label: string }[] = [
  { id: 'notesPerMinute', label: 'settings.roles.notesPerMinute' },
  { id: 'warningsOnJoin', label: 'settings.roles.warningsOnJoin' },
];

const valueOf = ({ data }: StaffNoteSettingsSnapshot): StaffNoteSettings => data;

export function StaffNoteLimits({ settings }: { settings: StaffNoteSettingsSnapshot }) {
  const { t, i18n } = useTranslation();
  const tableId = useId();
  const disabled = !useSettingsPageCanModify();
  const update = useUpdateStaffNoteSettings();
  const numbers = new Intl.NumberFormat(i18n.language);
  const draft = useSettingsDraft({
    snapshot: settings,
    fallback: settings.data,
    valueOf,
    save: async (value, base) => update.mutateAsync({ expectedVersion: base._meta.version, ...value }),
  });

  return (
    <AdvancedSettings>
      <SettingsTable className="max-sm:table-auto">
        {LIMITS.map(({ id, label }) => (
          <tr key={id}>
            <th id={`${tableId}-${id}`} scope="row" className="pr-6 text-left font-medium">{t(label)}</th>
            <td className="whitespace-nowrap">
              <NumberCell
                labelledBy={`${tableId}-${id}`}
                text={numbers.format(draft.value[id])}
                range={STAFF_NOTE_RANGES[id]}
                value={draft.value[id]}
                disabled={disabled}
                onChange={(value) => { draft.update((current) => ({ ...current, [id]: value })); }}
              />
            </td>
          </tr>
        ))}
      </SettingsTable>
    </AdvancedSettings>
  );
}
