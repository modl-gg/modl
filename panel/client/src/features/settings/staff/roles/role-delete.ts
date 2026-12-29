import { apiErrorCode } from '@/api/http-error.ts';

export const ROLE_IN_USE_CODE = 'ROLE_IN_USE';

export interface DeletableRole {
  readonly userCount: number;
}

export function canDeleteRole(role: DeletableRole): boolean {
  return role.userCount === 0;
}

export function isRoleInUseError(error: unknown): boolean {
  return apiErrorCode(error) === ROLE_IN_USE_CODE;
}
