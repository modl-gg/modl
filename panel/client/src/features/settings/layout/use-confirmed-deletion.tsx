import type { ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { useConfirmation, type ConfirmationRequest } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';

interface ConfirmedDeletionOptions<Item> {
  request: (item: Item) => Pick<ConfirmationRequest, 'title' | 'description'> & { action?: string };
  describeFailure: (error: unknown) => string;
  remove: (item: Item) => Promise<unknown>;
}

interface ConfirmedDeletion<Item> {
  requestDeletion: (item: Item) => void;
  dialog: ReactElement;
}

export function useConfirmedDeletion<Item>({ request, describeFailure, remove }: ConfirmedDeletionOptions<Item>): ConfirmedDeletion<Item> {
  const { t } = useTranslation();
  const confirmation = useConfirmation();

  const confirmAndDelete = async (item: Item) => {
    const confirmed = await confirmation.confirm({ action: t('common.delete'), destructive: true, ...request(item) });
    if (!confirmed) return;
    try {
      await remove(item);
    } catch (error) {
      toast({ title: t('toast.error'), description: describeFailure(error), variant: 'destructive' });
    }
  };

  return { requestDeletion: (item) => { void confirmAndDelete(item); }, dialog: confirmation.dialog };
}
