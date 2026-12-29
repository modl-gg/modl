import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { DEFAULT_STATUS_THRESHOLDS, usePatchStatusThresholds, useStatusThresholdSettings } from '@/features/ticket/ticket-settings';
import {
  useCreatePunishmentType,
  usePunishmentTypeConfigs,
  type CustomPunishmentCategory,
  type PunishmentTypeConfig,
} from '@/features/settings/moderation/punishment-types/punishment-types';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { INITIAL_PUNISHMENT_DEFAULTS, usePatchPunishmentDefaults, usePunishmentDefaults } from '@/features/settings/moderation/punishment-types/punishment-defaults';
import { refusalText } from '@/api/refusal-messages';
import { newPunishmentDurations, newPunishmentPoints } from './new-punishment-type';
import { useVersionedSettingsDraft } from '../../save/use-settings-draft';

const NO_PUNISHMENT_TYPES: PunishmentTypeConfig[] = [];

export function useStatusThresholdsDraft() {
  const { canLoadSettingsData } = usePermissions();
  const thresholdsQuery = useStatusThresholdSettings({ enabled: canLoadSettingsData('statusThresholds') });
  const patchThresholds = usePatchStatusThresholds();
  const draft = useVersionedSettingsDraft({
    persisted: thresholdsQuery.data,
    fallback: DEFAULT_STATUS_THRESHOLDS,
    save: patchThresholds.mutateAsync,
  });
  return { draft, saved: thresholdsQuery.data?.value ?? DEFAULT_STATUS_THRESHOLDS, load: thresholdsQuery };
}

export function usePunishmentDefaultsDraft() {
  const { canLoadSettingsData } = usePermissions();
  const defaultsQuery = usePunishmentDefaults({ enabled: canLoadSettingsData('punishmentTypes') });
  const patchDefaults = usePatchPunishmentDefaults();
  const draft = useVersionedSettingsDraft({
    persisted: defaultsQuery.data,
    fallback: INITIAL_PUNISHMENT_DEFAULTS,
    save: patchDefaults.mutateAsync,
  });
  return { draft, load: defaultsQuery };
}

export function usePunishmentTypesState() {
  const { t } = useTranslation();
  const { canLoadSettingsData } = usePermissions();
  const typesQuery = usePunishmentTypeConfigs({ enabled: canLoadSettingsData('punishmentTypes') });
  const punishmentTypes = typesQuery.data ?? NO_PUNISHMENT_TYPES;
  const createType = useCreatePunishmentType();
  const [isCreating, setIsCreating] = useState(false);

  const addPunishmentType = (name: string, category: CustomPunishmentCategory) => {
    createType.mutate(
      {
        name,
        category,
        durations: newPunishmentDurations(category),
        points: newPunishmentPoints(category),
      },
      {
        onSuccess: () => {
          setIsCreating(false);
        },
        onError: (error) => {
          toast({
            title: t('toast.error'),
            description: refusalText(error, t, t('settings.page.createPunishmentTypeFailed')),
            variant: 'destructive',
          });
        },
      },
    );
  };

  return {
    load: typesQuery,
    punishmentTypes,
    isCreating,
    openCreator: () => {
      setIsCreating(true);
    },
    closeCreator: () => {
      setIsCreating(false);
    },
    addPunishmentType,
    isAdding: createType.isPending,
  };
}
