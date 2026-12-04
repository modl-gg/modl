export const SUPER_ADMIN_ROLE = 'Super Admin';

const UNRANKED_ORDER = 999;

export interface RoleHierarchyInfo {
  readonly name: string;
  readonly order: number;
}

export interface RoleDefinition {
  readonly name: string;
  readonly order?: number;
}

export type RoleHierarchy = ReadonlyMap<string, RoleHierarchyInfo>;

export function buildRoleHierarchy(roles: readonly RoleDefinition[]): RoleHierarchy {
  return new Map(
    roles.map((role): [string, RoleHierarchyInfo] => [role.name, { name: role.name, order: role.order ?? UNRANKED_ORDER }])
  );
}

export function hasHigherAuthority(actorRole: string, targetRole: string, roleHierarchy: RoleHierarchy): boolean {
  const actor = roleHierarchy.get(actorRole);
  const target = roleHierarchy.get(targetRole);
  if (!actor || !target) return false;
  return actor.order < target.order;
}

export function canRemoveUser(removerRole: string, targetRole: string, roleHierarchy: RoleHierarchy): boolean {
  if (targetRole === SUPER_ADMIN_ROLE) return false;
  return hasHigherAuthority(removerRole, targetRole, roleHierarchy);
}

export function grantableRoles<Role extends RoleDefinition>(actorRole: string, roles: readonly Role[]): Role[] {
  const roleHierarchy = buildRoleHierarchy(roles);
  return roles.filter((role) => role.name !== SUPER_ADMIN_ROLE
    && (actorRole === SUPER_ADMIN_ROLE || hasHigherAuthority(actorRole, role.name, roleHierarchy)));
}
