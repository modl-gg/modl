import { useDraftOrder, type DraftOrder } from '@/features/settings/save/use-draft-order';
import type { Orderable } from '@/features/settings/save/draft-order';
import { useSaveFailureReporter } from './save-failure';
import { useSettingsSaveSource } from './SettingsSaveScope';

export function useSavedOrder<T extends Orderable>(
  source: readonly T[],
  persist: (ordered: T[]) => Promise<unknown>,
  isMovable?: (item: T) => boolean,
): DraftOrder<T> {
  const order = useDraftOrder(source, isMovable);
  const reportFailure = useSaveFailureReporter();

  useSettingsSaveSource({
    isDirty: order.isDirty,
    isValid: true,
    save: async () => {
      try {
        await persist(order.items);
        order.clear();
        return true;
      } catch (error) {
        reportFailure(error);
        return false;
      }
    },
    reset: order.clear,
  });

  return order;
}
