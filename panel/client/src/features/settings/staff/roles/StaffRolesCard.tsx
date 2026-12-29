import { useCallback, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { GroupRows } from '@/components/ui/GroupList';
import { STAFF_PERMISSION_CATEGORIES, useDeleteRole, usePermissions, useReorderRoles, useRoles, type StaffPermission, type StaffRole } from '@/features/settings/staff/members/staff';
import { useAuth } from '@/app/session/use-auth';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useFlipList } from '@/lib/browser/use-flip';
import { usePermissions as useUserPermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { describeError } from '@/api/http-error';
import { SUPER_ADMIN_ROLE } from '@/app/session/permissions';
import { indexRoleCatalog } from '@/features/settings/staff/roles/role-catalog';
import { isRoleInUseError } from '@/features/settings/staff/roles/role-delete';
import { canEditRole, editableRoleOrder, type RoleEditor } from '@/features/settings/staff/roles/role-order';
import { RoleCard } from './RoleCard';
import { RoleEditorDialog } from './RoleEditorDialog';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsLoading, SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { SettingsDndProvider } from '../../save/SettingsDndProvider';
import { useSavedOrder } from '../../save/use-saved-order';

const NO_ROLES: readonly StaffRole[] = [];
const NO_PERMISSIONS: readonly StaffPermission[] = [];
const UNRANKED_ORDER = Number.MAX_SAFE_INTEGER;

interface RoleEditorTarget {
  role: StaffRole | null;
}

function isSuperAdminRole(role: StaffRole): boolean {
  return role.name === SUPER_ADMIN_ROLE || role.id === 'super-admin';
}

export default function StaffRolesCard() {
  const { t } = useTranslation();
  const rolesQuery = useRoles();
  const permissionsQuery = usePermissions();
  const rolesData = rolesQuery.data;
  const permissionsData = permissionsQuery.data;
  const { user } = useAuth();
  const { hasPermission, isSuperAdmin } = useUserPermissions();
  const deleteRole = useDeleteRole();
  const { mutateAsync: reorderRoles } = useReorderRoles();
  const [editorTarget, setEditorTarget] = useState<RoleEditorTarget | null>(null);
  const confirmation = useConfirmation();
  const canModify = useSettingsPageCanModify();

  const roles = rolesData?.roles ?? NO_ROLES;
  const permissionCatalog = permissionsData?.permissions ?? NO_PERMISSIONS;
  const catalog = useMemo(() => indexRoleCatalog(permissionCatalog, STAFF_PERMISSION_CATEGORIES), [permissionCatalog]);
  const editorOrder = roles.find((role) => role.name === user?.role)?.order ?? UNRANKED_ORDER;
  const editor = useMemo<RoleEditor>(() => ({ superAdmin: isSuperAdmin, order: editorOrder }), [isSuperAdmin, editorOrder]);
  const rankedRoles = useMemo(
    () => roles.filter((role) => !isSuperAdminRole(role)).map((role) => ({ ...role, ordinal: role.order })),
    [roles],
  );
  const isRoleEditable = useCallback((role: StaffRole) => canModify && canEditRole(role, editor), [canModify, editor]);
  const roleOrder = useSavedOrder(rankedRoles, async (ordered) => {
    const positions = editableRoleOrder(ordered, editor);
    if (positions.length > 0) await reorderRoles(positions);
  }, isRoleEditable);
  const roleList = useFlipList<HTMLDivElement>(roleOrder.items.map((role) => role.id));

  if (user === null) return <SettingsLoading />;
  if (!isSettingsLoadReady([rolesQuery, permissionsQuery])) return <SettingsLoadPlaceholder loads={[rolesQuery, permissionsQuery]} />;

  const canGrant = (permissionId: string) => isSuperAdmin || hasPermission(permissionId);

  const removeRole = async (role: StaffRole) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.roles.deleteRoleTitle'),
      description: t('settings.roles.deleteRoleConfirm', { name: role.name }),
      action: t('common.delete'),
      destructive: true,
    });
    if (!confirmed) return;
    deleteRole.mutate(role.id, {
      onError: (error) => {
        const description = isRoleInUseError(error)
          ? t('settings.roles.deleteRoleInUse')
          : describeError(error, t('settings.roles.deleteRoleFailed'));
        toast({ title: t('toast.error'), description, variant: 'destructive' });
      },
    });
  };

  return (
    <>
      <SettingsPageAction>
        <SettingsPageActionButton icon={Plus} label={t('settings.roles.createRole')} onClick={() => { setEditorTarget({ role: null }); }} />
      </SettingsPageAction>
      <SettingsDndProvider>
        <GroupRows ref={roleList.ref}>
          {roleOrder.items.map((role, index) => (
            <RoleCard
              key={role.id}
              role={role}
              index={index}
              count={roleOrder.items.length}
              editable={isRoleEditable(role)}
              catalog={catalog}
              isSettling={roleList.isSettling}
              canMove={roleOrder.canMove}
              onMove={roleOrder.move}
              onEdit={(edited) => { setEditorTarget({ role: edited }); }}
              onDelete={(deleted) => { void removeRole(deleted); }}
            />
          ))}
        </GroupRows>
      </SettingsDndProvider>

      {editorTarget !== null && (
        <RoleEditorDialog role={editorTarget.role} catalog={catalog} canGrant={canGrant} onClose={() => { setEditorTarget(null); }} />
      )}

      {confirmation.dialog}
    </>
  );
}
