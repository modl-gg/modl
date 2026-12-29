import { useTranslation } from 'react-i18next';
import { GripVertical } from 'lucide-react';
import type { SortHandle } from '@/lib/sorting/use-sortable';
import { cn } from '@/lib/utils';

export function SortGrip({ handle, className }: { handle: SortHandle; className?: string }) {
  const { t } = useTranslation();
  return (
    <button
      ref={handle.ref}
      type="button"
      aria-label={handle.groupLabel === null
        ? t('common.reorderItem', { item: handle.itemLabel })
        : t('common.reorderItemInGroup', { item: handle.itemLabel, group: handle.groupLabel })}
      aria-keyshortcuts="ArrowUp ArrowDown"
      onKeyDown={handle.onKeyDown}
      className={cn('-m-1 shrink-0 cursor-grab rounded p-1 text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring', className)}
    >
      <GripVertical className="h-4 w-4" aria-hidden="true" />
    </button>
  );
}
