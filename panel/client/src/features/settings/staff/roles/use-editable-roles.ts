import { useMemo } from 'react';
import { SUPER_ADMIN_ROLE } from '@/app/session/permissions';
import { useAuth } from '@/app/session/use-auth';
import { usePermissions } from '@/app/session/use-permissions';
import { useRoles, type StaffRole } from '@/features/settings/staff/members/staff';
import { canEditRole, type RoleEditor } from './role-order';

const NO_ROLES: readonly StaffRole[] = [];
const UNRANKED_ORDER = Number.MAX_SAFE_INTEGER;

function isSuperAdminRole(role: StaffRole): boolean {
  return role.name === SUPER_ADMIN_ROLE || role.id === 'super-admin';
}

export function useEditableRoles() {
  const load = useRoles();
  const { user } = useAuth();
  const { isSuperAdmin } = usePermissions();
  const all = load.data?.roles ?? NO_ROLES;
  const roles = useMemo(() => all.filter((role) => !isSuperAdminRole(role)), [all]);
  const editorOrder = all.find((role) => role.name === user?.role)?.order ?? UNRANKED_ORDER;
  const editor = useMemo<RoleEditor>(() => ({ superAdmin: isSuperAdmin, order: editorOrder }), [isSuperAdmin, editorOrder]);

  return { load, roles, editor, canEdit: (role: StaffRole) => canEditRole(role, editor) };
}
