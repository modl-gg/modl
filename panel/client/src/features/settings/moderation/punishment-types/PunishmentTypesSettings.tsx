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
import { SettingsPageActionButton, useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { SettingsTabs } from '../../layout/SettingsTabs';
import { isSettingsLoadReady } from '../../layout/settings-load';
import NewPunishmentTypeDialog from './NewPunishmentTypeDialog';
import { PunishmentGeneralTab } from './PunishmentGeneralTab';
import { punishmentTypeActions, type PunishmentTypeAction } from './punishment-type-action';
import type { PunishmentTypeConfig } from './punishment-types';
import { usePunishmentTypesState } from './use-punishment-settings-state';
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

function PunishmentTypeList({ state }: { state: ReturnType<typeof usePunishmentTypesState> }) {
  const { t } = useTranslation();
  const deletion = usePunishmentTypeDeletion();

  if (!isSettingsLoadReady([state.load])) return <SettingsLoadPlaceholder loads={[state.load]} />;

  const custom = state.punishmentTypes.filter((type) => isCustomPunishmentOrdinal(type.ordinal));
  const groups = [
    { id: 'gameplay', title: t(PUNISHMENT_CATEGORY_LABEL_KEYS.gameplay), types: custom.filter((type) => type.category === 'Gameplay') },
    { id: 'social', title: t(PUNISHMENT_CATEGORY_LABEL_KEYS.social), types: custom.filter((type) => type.category === 'Social') },
    { id: 'core', title: t('settings.punishment.coreAdminPunishments'), types: state.punishmentTypes.filter((type) => isManualPunishmentOrdinal(type.ordinal)) },
  ];

  return (
    <div className="space-y-9">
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

export default function PunishmentTypesSettings() {
  const { t } = useTranslation();
  const state = usePunishmentTypesState();

  return (
    <SettingsTabs
      tabs={[
        {
          id: 'types',
          label: t('settings.punishment.types'),
          action: isSettingsLoadReady([state.load]) && (
            <SettingsPageActionButton icon={Plus} label={t('settings.punishment.addNewType')} onClick={state.openCreator} />
          ),
          content: <PunishmentTypeList state={state} />,
        },
        { id: 'general', label: t('settings.groups.general'), content: <PunishmentGeneralTab /> },
      ]}
    />
  );
}
