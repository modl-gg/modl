import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { Plus } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { PUNISHMENT_CATEGORY_LABEL_KEYS } from '@/features/punishment/punishment-category-labels';
import { isConfigurableInSettings, isCustomPunishmentOrdinal, isManualPunishmentOrdinal } from '@/features/punishment/manual-punishments';
import { settingsItemPath } from '@/features/settings/settings-access';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import NewPunishmentTypeDialog from './NewPunishmentTypeDialog';
import { punishmentTypeActions, type PunishmentTypeAction } from './punishment-type-action';
import type { PunishmentTypeConfig } from './punishment-types';
import { usePunishmentDefaultsDraft, usePunishmentTypesState } from './use-punishment-settings-state';
import { usePunishmentTypeDeletion } from './use-punishment-type-deletion';

const ACTION_BADGES = {
  ban: { labelKey: 'settings.punishmentTypeDialog.kindBan', variant: 'destructive' },
  mute: { labelKey: 'settings.punishmentTypeDialog.kindMute', variant: 'warning' },
  kick: { labelKey: 'settings.punishmentTypeDialog.kindKick', variant: 'secondary' },
} as const satisfies Record<PunishmentTypeAction, { labelKey: string; variant: string }>;

interface PunishmentTypeRowProps {
  type: PunishmentTypeConfig;
  onDelete: (type: PunishmentTypeConfig) => void;
}

function PunishmentTypeRow({ type, onDelete }: PunishmentTypeRowProps) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const canModify = useSettingsPageCanModify();
  const editorPath = canModify && isConfigurableInSettings(type.ordinal) ? settingsItemPath('punishment-types', type.ordinal) : undefined;

  return (
    <ListRow
      number={type.ordinal}
      title={type.name}
      href={editorPath}
      column={punishmentTypeActions(type).map((action) => (
        <Badge key={action} variant={ACTION_BADGES[action].variant}>{t(ACTION_BADGES[action].labelKey)}</Badge>
      ))}
      actions={editorPath !== undefined && (
        <>
          <IconAction variant="secondary" icon={PencilSolid} label={t('common.configure')} onClick={() => { navigate(editorPath); }} />
          {isCustomPunishmentOrdinal(type.ordinal) && (
            <IconAction
              variant="secondary"
              icon={TrashSolid}
              label={t('settings.punishment.deletePunishmentType')}
              destructive
              onClick={() => { onDelete(type); }}
            />
          )}
        </>
      )}
    />
  );
}

const byOrdinal = (a: PunishmentTypeConfig, b: PunishmentTypeConfig) => a.ordinal - b.ordinal;

export default function PunishmentTypesSettings() {
  const { t } = useTranslation();
  const state = usePunishmentTypesState();
  const { draft: defaults, load: defaultsLoad } = usePunishmentDefaultsDraft();
  const deletion = usePunishmentTypeDeletion();
  const canModify = useSettingsPageCanModify();
  const silentSwitchId = useId();
  const loads = [state.load, defaultsLoad];

  if (!isSettingsLoadReady(loads)) return <SettingsLoadPlaceholder loads={loads} />;

  const custom = state.punishmentTypes.filter((type) => isCustomPunishmentOrdinal(type.ordinal));
  const groups = [
    { id: 'gameplay', title: t(PUNISHMENT_CATEGORY_LABEL_KEYS.gameplay), types: custom.filter((type) => type.category === 'Gameplay') },
    { id: 'social', title: t(PUNISHMENT_CATEGORY_LABEL_KEYS.social), types: custom.filter((type) => type.category === 'Social') },
    { id: 'core', title: t('settings.punishment.coreAdminPunishments'), types: state.punishmentTypes.filter((type) => isManualPunishmentOrdinal(type.ordinal)) },
  ];

  return (
    <div className="space-y-9">
      <SettingsPageAction>
        <SettingsPageActionButton icon={Plus} label={t('settings.punishment.addNewType')} onClick={state.openCreator} />
      </SettingsPageAction>
      <SwitchRow
        id={silentSwitchId}
        label={t('settings.punishment.silentByDefault')}
        hint={t('settings.punishment.silentByDefaultHint')}
        checked={defaults.value.silent}
        disabled={!canModify}
        onChange={(silent) => { defaults.update({ silent }); }}
      />
      {groups.map((group, index) => (
        <ListGroup
          key={group.id}
          title={group.title}
          count={group.types.length}
          column={index === 0 ? t('settings.punishment.action') : undefined}
        >
          <ListRows>
            {group.types.toSorted(byOrdinal).map((type) => (
              <PunishmentTypeRow key={type.ordinal} type={type} onDelete={deletion.requestDeletion} />
            ))}
          </ListRows>
        </ListGroup>
      ))}

      {deletion.dialog}

      {state.isCreating && (
        <NewPunishmentTypeDialog isSaving={state.isAdding} onSubmit={state.addPunishmentType} onClose={state.closeCreator} />
      )}
    </div>
  );
}
