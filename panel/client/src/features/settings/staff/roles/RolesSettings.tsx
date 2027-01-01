import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { Plus } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { useReorderRoles, type StaffRole } from '@/features/settings/staff/members/staff';
import { settingsItemPath } from '@/features/settings/settings-access';
import { useFlipList } from '@/lib/browser/use-flip';
import { useSortable } from '@/lib/sorting/use-sortable';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { SettingsDndProvider } from '../../save/SettingsDndProvider';
import { useSavedOrder } from '../../save/use-saved-order';
import { NewRoleDialog } from './NewRoleDialog';
import { StaffNoteLimits } from './StaffNoteLimits';
import { canDeleteRole } from './role-delete';
import { editableRoleOrder } from './role-order';
import { useStaffNoteSettings } from './staff-note-settings';
import { useEditableRoles } from './use-editable-roles';
import { useRoleDeletion } from './use-role-deletion';

const ROLE_DRAG_TYPE = 'role';

interface RoleRowProps {
  role: StaffRole;
  index: number;
  count: number;
  editable: boolean;
  isSettling: () => boolean;
  canMove: (from: number, to: number) => boolean;
  onMove: (dragIndex: number, hoverIndex: number) => void;
  onDelete: (role: StaffRole) => void;
}

function RoleRow({ role, index, count, editable, isSettling, canMove, onMove, onDelete }: RoleRowProps) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const editorPath = settingsItemPath('roles', role.id);
  const sortable = useSortable<HTMLDivElement>({
    type: ROLE_DRAG_TYPE,
    id: role.id,
    label: role.name,
    index,
    count,
    disabled: !editable,
    canMove,
    isSettling,
    onMove,
  });

  return (
    <ListRow
      ref={sortable.ref}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={role.name}
      description={role.description}
      href={editable ? editorPath : undefined}
      column={<><span className="sm:sr-only">{t('settings.pages.members')}:</span>{role.userCount}</>}
      actions={editable && (
        <>
          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.roles.editRole')} onClick={() => { navigate(editorPath); }} />
          <IconAction
            variant="secondary"
            icon={TrashSolid}
            label={t('settings.roles.deleteRole')}
            destructive
            lockedReason={canDeleteRole(role) ? undefined : t('settings.needs.roleMembers')}
            onClick={() => { onDelete(role); }}
          />
        </>
      )}
    />
  );
}

export default function RolesSettings() {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const canModify = useSettingsPageCanModify();
  const { load, roles, editor, canEdit } = useEditableRoles();
  const { mutateAsync: reorderRoles } = useReorderRoles();
  const deletion = useRoleDeletion();
  const noteSettings = useStaffNoteSettings();
  const [isCreating, setIsCreating] = useState(false);
  const rankedRoles = useMemo(() => roles.map((role) => ({ ...role, ordinal: role.order })), [roles]);
  const isRoleEditable = (role: StaffRole) => canModify && canEdit(role);
  const roleOrder = useSavedOrder(rankedRoles, async (ordered) => {
    const positions = editableRoleOrder(ordered, editor);
    if (positions.length > 0) await reorderRoles(positions);
  }, isRoleEditable);
  const roleList = useFlipList<HTMLDivElement>(roleOrder.items.map((role) => role.id));

  const loads = [load, noteSettings];
  if (!isSettingsLoadReady(loads)) return <SettingsLoadPlaceholder loads={loads} />;

  return (
    <>
      <SettingsPageAction>
        <SettingsPageActionButton icon={Plus} label={t('settings.roles.createRole')} lockedReason={roleOrder.isDirty ? t('settings.needs.savedOrder') : undefined} onClick={() => { setIsCreating(true); }} />
      </SettingsPageAction>
      <SettingsDndProvider>
        <ListGroup title={t('settings.pages.roles')} count={roleOrder.items.length} column={t('settings.pages.members')}>
          <ListRows ref={roleList.ref}>
            {roleOrder.items.map((role, index) => (
              <RoleRow
                key={role.id}
                role={role}
                index={index}
                count={roleOrder.items.length}
                editable={isRoleEditable(role)}
                isSettling={roleList.isSettling}
                canMove={roleOrder.canMove}
                onMove={roleOrder.move}
                onDelete={deletion.requestDeletion}
              />
            ))}
          </ListRows>
        </ListGroup>
      </SettingsDndProvider>
      {noteSettings.data && <StaffNoteLimits settings={noteSettings.data} />}

      {isCreating && (
        <NewRoleDialog
          onCreated={(role) => { navigate(settingsItemPath('roles', role.id)); }}
          onClose={() => { setIsCreating(false); }}
        />
      )}
      {deletion.dialog}
    </>
  );
}
