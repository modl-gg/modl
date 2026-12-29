import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { DEFAULT_STATUS_THRESHOLDS, usePatchStatusThresholds, useStatusThresholdSettings } from '@/features/ticket/ticket-settings';
import {
  useCreatePunishmentType,
  useDeletePunishmentType,
  usePunishmentTypeConfigs,
  useUpdatePunishmentType,
  type CustomPunishmentCategory,
  type PunishmentTypeConfig,
  type PunishmentTypeUpdate,
} from '@/features/settings/moderation/punishment-types/punishment-types';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { INITIAL_PUNISHMENT_DEFAULTS, usePatchPunishmentDefaults, usePunishmentDefaults } from '@/features/settings/moderation/punishment-types/punishment-defaults';
import { isCustomPunishmentOrdinal } from '@/features/punishment/manual-punishments';
import { refusalText } from '@/api/refusal-messages';
import { sameValue } from '@/features/settings/save/settings-save-model';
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
  const deleteType = useDeletePunishmentType();
  const updateType = useUpdatePunishmentType();
  const [isCreating, setIsCreating] = useState(false);
  const [editingType, setEditingType] = useState<PunishmentTypeConfig | null>(null);

  const showError = (error: unknown, fallbackKey: string) => {
    toast({ title: t('toast.error'), description: refusalText(error, t, t(fallbackKey)), variant: 'destructive' });
  };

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
          showError(error, 'settings.page.createPunishmentTypeFailed');
        },
      },
    );
  };

  const removePunishmentType = (id: number) => {
    const type = punishmentTypes.find((candidate) => candidate.id === id);
    if (type === undefined || !isCustomPunishmentOrdinal(type.ordinal)) return;
    deleteType.mutate(type.ordinal, {
      onError: (error) => {
        showError(error, 'settings.page.deletePunishmentTypeFailed');
      },
    });
  };

  const editPunishmentType = ({ id }: { id: number }) => {
    setEditingType(punishmentTypes.find((candidate) => candidate.id === id) ?? null);
  };

  const saveEditedType = (update: PunishmentTypeUpdate) => {
    if (sameValue(update.opened, update.edited)) {
      setEditingType(null);
      return;
    }
    updateType.mutate(update, {
      onSuccess: () => {
        setEditingType(null);
      },
      onError: (error) => {
        showError(error, 'settings.page.updatePunishmentTypeFailed');
      },
    });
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
    removePunishmentType,
    editPunishmentType,
    editingType,
    closeEditor: () => {
      setEditingType(null);
    },
    saveEditedType,
    isSavingEditedType: updateType.isPending,
  };
}
