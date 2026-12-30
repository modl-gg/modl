import { useId, useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { Redirect } from 'wouter';
import { apiErrorCode } from '@/api/http-error';
import { refusalText } from '@/api/refusal-messages';
import { usePermissions } from '@/app/session/use-permissions';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { TrashSolid } from '@/components/ui/solid-icons';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { ROLE_LIMITS } from '@/features/settings/limits';
import { settingsPagePath } from '@/features/settings/settings-access';
import type { SettingsItemProps } from '@/features/settings/settings-pages';
import {
  ROLE_CHANGED_CODE,
  STAFF_PERMISSION_CATEGORIES,
  usePermissions as usePermissionCatalog,
  useUpdateRole,
  type RoleFields,
  type StaffPermission,
  type StaffRole,
} from '@/features/settings/staff/members/staff';
import { SettingsPageAction, SettingsPageActionButton, SettingsPageFrame } from '../../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { SettingsSaveScope } from '../../save/SettingsSaveScope';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { RolePermissions } from './RolePermissions';
import { indexRoleCatalog } from './role-catalog';
import { canDeleteRole } from './role-delete';
import { useEditableRoles } from './use-editable-roles';
import { useRoleDeletion } from './use-role-deletion';

const LIST_PATH = settingsPagePath('roles');

function roleFieldsOf({ name, description, permissions }: RoleFields): RoleFields {
  return { name, description, permissions: permissions.toSorted() };
}

function hasName({ name }: RoleFields): boolean {
  return name.trim() !== '';
}

interface RoleFormProps {
  role: StaffRole;
  permissions: readonly StaffPermission[];
}

function RoleForm({ role, permissions }: RoleFormProps) {
  const { t } = useTranslation();
  const id = useId();
  const { hasPermission, isSuperAdmin } = usePermissions();
  const updateRole = useUpdateRole();
  const deletion = useRoleDeletion();
  const catalog = useMemo(() => indexRoleCatalog(permissions, STAFF_PERMISSION_CATEGORIES), [permissions]);
  const { value, update } = useSettingsDraft({
    snapshot: role,
    fallback: roleFieldsOf(role),
    valueOf: roleFieldsOf,
    save: async (edited, opened) => updateRole.mutateAsync({
      id: opened.id,
      expectedUpdatedAt: opened.updatedAt,
      name: edited.name.trim(),
      description: edited.description.trim(),
      permissions: edited.permissions,
    }),
    isValid: hasName,
    describeRejection: (error) => (apiErrorCode(error) === ROLE_CHANGED_CODE ? null : refusalText(error, t, t('settings.roles.saveRoleFailed'))),
  });

  return (
    <>
      <SettingsPageAction>
        <SettingsPageActionButton
          icon={TrashSolid}
          label={t('settings.roles.deleteRole')}
          destructive
          disabled={deletion.isDeleting}
          lockedReason={canDeleteRole(role) ? undefined : t('settings.needs.roleMembers')}
          onClick={() => { deletion.requestDeletion(role); }}
        />
      </SettingsPageAction>
      <Tabs defaultValue="general">
        <TabsList>
          <TabsTrigger value="general" invalid={!hasName(value)}>{t('settings.groups.general')}</TabsTrigger>
          <TabsTrigger value="permissions">{t('settings.roles.permissions')}</TabsTrigger>
        </TabsList>
        <TabsContent value="general" className="mt-7 space-y-6">
          <div className="space-y-2">
            <Label htmlFor={`${id}-name`}>{t('settings.roles.roleName')}</Label>
            <Input
              id={`${id}-name`}
              value={value.name}
              maxLength={ROLE_LIMITS.nameLength}
              aria-invalid={!hasName(value)}
              onChange={(event) => { const name = event.target.value; update((current) => ({ ...current, name })); }}
            />
          </div>
          <div className="space-y-2">
            <Label htmlFor={`${id}-description`}>{t('settings.tickets.descriptionOptional')}</Label>
            <Input
              id={`${id}-description`}
              value={value.description}
              maxLength={ROLE_LIMITS.descriptionLength}
              placeholder={t('settings.roles.roleDescriptionPlaceholder')}
              onChange={(event) => { const description = event.target.value; update((current) => ({ ...current, description })); }}
            />
          </div>
        </TabsContent>
        <TabsContent value="permissions" className="mt-7">
          <RolePermissions
            catalog={catalog}
            held={value.permissions}
            canGrant={(permissionId) => isSuperAdmin || hasPermission(permissionId)}
            onChange={(change) => { update((current) => roleFieldsOf({ ...current, permissions: change(current.permissions) })); }}
          />
        </TabsContent>
      </Tabs>
      {deletion.dialog}
    </>
  );
}

export default function RoleEditor({ item, canModify }: SettingsItemProps) {
  const { load, roles, canEdit } = useEditableRoles();
  const permissions = usePermissionCatalog();
  const loads = [load, permissions];

  if (!canModify) return <Redirect to={LIST_PATH} replace />;
  if (permissions.data === undefined || !isSettingsLoadReady(loads)) return <SettingsLoadPlaceholder loads={loads} />;

  const role = roles.find((candidate) => candidate.id === item);
  if (role === undefined || !canEdit(role)) return <Redirect to={LIST_PATH} replace />;

  return (
    <SettingsPageFrame title={role.name} back={LIST_PATH} canModify={canModify}>
      <SettingsSaveScope>
        <RoleForm role={role} permissions={permissions.data.permissions} />
      </SettingsSaveScope>
    </SettingsPageFrame>
  );
}
