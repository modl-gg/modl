import { useMemo } from 'react';
import type { PunishmentTypeConfig } from '@/features/punishment/issue/punishment-preview';
import { usePermissions } from '@/app/session/use-permissions';
import {
  allPunishmentTypes,
  categorizePunishmentTypes,
  permittedPunishmentTypes,
  type PunishmentTypesByCategory,
} from '@/features/punishment/issue/punishment-categories';

const NO_PUNISHMENT_TYPES: readonly PunishmentTypeConfig[] = [];

export interface PunishmentTypeCatalog {
  readonly punishmentTypes: readonly PunishmentTypeConfig[];
  readonly permittedTypesByCategory: PunishmentTypesByCategory;
}

export function usePunishmentTypeCatalog(configuredTypes: readonly PunishmentTypeConfig[] | undefined): PunishmentTypeCatalog {
  const { hasPermission } = usePermissions();
  const types = configuredTypes ?? NO_PUNISHMENT_TYPES;
  const typesByCategory = useMemo(() => categorizePunishmentTypes(types), [types]);
  const permittedTypesByCategory = useMemo(
    () => permittedPunishmentTypes(typesByCategory, hasPermission),
    [typesByCategory, hasPermission],
  );
  const punishmentTypes = useMemo(() => allPunishmentTypes(typesByCategory), [typesByCategory]);
  return { punishmentTypes, permittedTypesByCategory };
}
