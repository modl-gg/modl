import { useTranslation } from 'react-i18next';
import { useDiscardImport } from '@/features/setup/steps/import/hosted-import';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toastFailure } from '@/api/failure-toast';

export function useImportDiscard(importId: string) {
  const { t } = useTranslation();
  const discard = useDiscardImport();
  const confirmation = useConfirmation();

  const discardNow = () => {
    discard.mutate(importId, {
      onError: (error) => {
        toastFailure(error, { title: t('toast.error'), description: t('pages.setup.import.discardFailed') });
      },
    });
  };

  const confirmDiscard = async (beforeDiscard?: () => void) => {
    const confirmed = await confirmation.confirm({
      title: t('pages.setup.import.review.discardTitle'),
      description: t('pages.setup.import.review.discardDesc'),
      action: t('pages.setup.import.review.discard'),
      destructive: true,
    });
    if (!confirmed) return;
    beforeDiscard?.();
    discardNow();
  };

  return { pending: discard.isPending, discardNow, confirmDiscard, dialog: confirmation.dialog };
}
