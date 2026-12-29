import type { ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';

interface ConfirmedDeletionOptions<Item> {
  title: string;
  describe: (item: Item) => string;
  describeFailure: (error: unknown) => string;
  remove: (item: Item) => Promise<unknown>;
}

interface ConfirmedDeletion<Item> {
  requestDeletion: (item: Item) => void;
  dialog: ReactElement;
}

export function useConfirmedDeletion<Item>({ title, describe, describeFailure, remove }: ConfirmedDeletionOptions<Item>): ConfirmedDeletion<Item> {
  const { t } = useTranslation();
  const confirmation = useConfirmation();

  const confirmAndDelete = async (item: Item) => {
    const confirmed = await confirmation.confirm({ title, description: describe(item), action: t('common.delete'), destructive: true });
    if (!confirmed) return;
    try {
      await remove(item);
    } catch (error) {
      toast({ title: t('toast.error'), description: describeFailure(error), variant: 'destructive' });
    }
  };

  return { requestDeletion: (item) => { void confirmAndDelete(item); }, dialog: confirmation.dialog };
}
