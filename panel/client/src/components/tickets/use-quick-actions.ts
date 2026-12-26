import { useQuickResponses } from '@/hooks/data/ticket-settings';
import { usePermissions } from '@/hooks/use-permissions';
import { showsAppealDecision } from '@/lib/punishment-actions';
import type { TicketCategory } from '@/lib/ticket-categories';
import { quickActionsFor, type QuickActionEntry } from './quick-actions';

export function useQuickActions(category: TicketCategory): readonly QuickActionEntry[] {
  const { hasPermission, canCloseTickets } = usePermissions();
  const { data: quickResponses } = useQuickResponses();
  return quickActionsFor(
    quickResponses?.data,
    category,
    (decision) => showsAppealDecision(hasPermission, decision),
    canCloseTickets,
  );
}
