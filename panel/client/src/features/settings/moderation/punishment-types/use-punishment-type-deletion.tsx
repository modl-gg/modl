import type { ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { refusalText } from '@/api/refusal-messages';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { useDeletePunishmentType, type PunishmentTypeConfig } from './punishment-types';

interface PunishmentTypeDeletion {
  requestDeletion: (type: PunishmentTypeConfig) => void;
  isDeleting: boolean;
  dialog: ReactElement;
}

export function usePunishmentTypeDeletion(): PunishmentTypeDeletion {
  const { t } = useTranslation();
  const confirmation = useConfirmation();
  const deleteType = useDeletePunishmentType();

  const confirmAndDelete = async (type: PunishmentTypeConfig) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.punishment.deletePunishmentType'),
      description: t('settings.punishment.deletePunishmentTypeConfirm', { name: type.name }),
      action: t('common.delete'),
      destructive: true,
    });
    if (!confirmed) return;
    deleteType.mutate(type.ordinal, {
      onError: (error) => {
        toast({
          title: t('toast.error'),
          description: refusalText(error, t, t('settings.page.deletePunishmentTypeFailed')),
          variant: 'destructive',
        });
      },
    });
  };

  return {
    requestDeletion: (type) => { void confirmAndDelete(type); },
    isDeleting: deleteType.isPending,
    dialog: confirmation.dialog,
  };
}
