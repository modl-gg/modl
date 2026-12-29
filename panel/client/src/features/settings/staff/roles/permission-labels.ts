import type { TFunction } from 'i18next';
import { PERMISSIONS } from '@/app/session/permissions.ts';

export interface PermissionText {
  readonly name: string;
  readonly description: string;
}

export interface PermissionLabelKeys {
  readonly nameKey: string;
  readonly descriptionKey: string;
}

const LABELLED_PERMISSIONS: ReadonlySet<string> = new Set(Object.values(PERMISSIONS));

function slugOf(permissionId: string): string {
  return permissionId.replace(/\.([a-z])/g, (_separator, letter: string) => letter.toUpperCase());
}

export function permissionLabelKeys(permissionId: string): PermissionLabelKeys | undefined {
  if (!LABELLED_PERMISSIONS.has(permissionId)) return undefined;
  const slug = slugOf(permissionId);
  return {
    nameKey: `settings.roles.permissionName.${slug}`,
    descriptionKey: `settings.roles.permissionDescription.${slug}`,
  };
}

export function permissionText(permission: PermissionText & { readonly id: string }, t: TFunction): PermissionText {
  const keys = permissionLabelKeys(permission.id);
  if (keys === undefined) return { name: permission.name, description: permission.description };
  return { name: t(keys.nameKey), description: t(keys.descriptionKey) };
}
