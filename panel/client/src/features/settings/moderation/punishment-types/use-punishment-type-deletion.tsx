import { useTranslation } from 'react-i18next';
import { refusalText } from '@/api/refusal-messages';
import { useConfirmedDeletion } from '../../layout/use-confirmed-deletion';
import { useDeletePunishmentType, type PunishmentTypeConfig } from './punishment-types';

export function usePunishmentTypeDeletion() {
  const { t } = useTranslation();
  const deleteType = useDeletePunishmentType();
  const deletion = useConfirmedDeletion<PunishmentTypeConfig>({
    request: ({ name }) => ({
      title: t('settings.punishment.deletePunishmentType'),
      description: t('settings.punishment.deletePunishmentTypeConfirm', { name }),
    }),
    describeFailure: (error) => refusalText(error, t, t('settings.page.deletePunishmentTypeFailed')),
    remove: async ({ ordinal }) => deleteType.mutateAsync(ordinal),
  });
  return { ...deletion, isDeleting: deleteType.isPending };
}
